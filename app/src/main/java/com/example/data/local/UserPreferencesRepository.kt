package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "rchub_prefs")

data class UserPrefs(
    val apiKey: String = DEFAULT_API_KEY,
    val baseUrl: String = "",
    val webCount: Int = 1,
    val inputRange: String = "",
    val inputPassword: String = "",
    val autoRequestNumber: Boolean = true,
    val checkNumberBeforeCreate: Boolean = true,
    val createdAccountsJson: String = "",
    val savedHistoryJson: String = "",
    val hideTelegramDialog: Boolean = false,
    val proxyEnabled: Boolean = false,
    val proxyProtocol: String = "HTTP",
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val proxyUsername: String = "",
    val proxyPassword: String = "",
    val proxyPoolText: String = "",
    val proxyRawInput: String = "",
    val numberCheckProxyEnabled: Boolean = false,
    val autoCopyOtp: Boolean = true,
    val autoRefreshEnabled: Boolean = true,
    val createQuality: String = "MEDIUM",
    val notificationsEnabled: Boolean = true,
    val lastNoticeId: Long = 0L,
    val dismissedNoticeId: Long = 0L,
    val activeNoticesJson: String = "",
    val noticeHistoryJson: String = ""
) {
    companion object {
        val DEFAULT_BASE_URL: String
            get() = com.example.core.AppConfigSync.resolveBaseEndpoint()
        const val DEFAULT_API_KEY = ""
        val TARGET_IDENTIFY_URL: String
            get() = com.example.core.AppConfigSync.resolveIdentifyEndpoint()
        val TARGET_FACEBOOK_URL: String
            get() = com.example.core.AppConfigSync.resolveRegEndpoint()
        const val TARGET_LIVE_CHECK_URL = "https://dongvanfb.net/check_live_uid/"
    }
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("api_key")
        val WEB_COUNT = intPreferencesKey("web_count")
        val INPUT_RANGE = stringPreferencesKey("input_range")
        val INPUT_PASSWORD = stringPreferencesKey("input_password")
        val AUTO_REQUEST_NUMBER = booleanPreferencesKey("auto_request_number")
        val CHECK_NUMBER_BEFORE_CREATE = booleanPreferencesKey("check_number_before_create")
        val CREATED_ACCOUNTS_JSON = stringPreferencesKey("created_accounts_json")
        val SAVED_HISTORY_JSON = stringPreferencesKey("saved_history_json")
        val HIDE_TELEGRAM_DIALOG = booleanPreferencesKey("hide_telegram_dialog")
        val PROXY_ENABLED = booleanPreferencesKey("proxy_enabled")
        val PROXY_PROTOCOL = stringPreferencesKey("proxy_protocol")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")
        val PROXY_USERNAME = stringPreferencesKey("proxy_username")
        val PROXY_PASSWORD = stringPreferencesKey("proxy_password")
        val PROXY_POOL_TEXT = stringPreferencesKey("proxy_pool_text")
        val PROXY_RAW_INPUT = stringPreferencesKey("proxy_raw_input")
        val NUMBER_CHECK_PROXY_ENABLED = booleanPreferencesKey("number_check_proxy_enabled")
        val AUTO_COPY_OTP = booleanPreferencesKey("auto_copy_otp")
        val AUTO_REFRESH_ENABLED = booleanPreferencesKey("auto_refresh_enabled")
        val CREATE_QUALITY = stringPreferencesKey("create_quality")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val LAST_NOTICE_ID = longPreferencesKey("last_notice_id")
        val DISMISSED_NOTICE_ID = longPreferencesKey("dismissed_notice_id")
        val ACTIVE_NOTICES_JSON = stringPreferencesKey("active_notices_json")
        val NOTICE_HISTORY_JSON = stringPreferencesKey("notice_history_json")
    }

    val userPrefsFlow: Flow<UserPrefs> = context.dataStore.data.map { prefs ->
        UserPrefs(
            apiKey = prefs[Keys.API_KEY] ?: UserPrefs.DEFAULT_API_KEY,
            baseUrl = UserPrefs.DEFAULT_BASE_URL,
            webCount = (prefs[Keys.WEB_COUNT] ?: 1).coerceIn(1, 5),
            inputRange = prefs[Keys.INPUT_RANGE] ?: "",
            inputPassword = prefs[Keys.INPUT_PASSWORD] ?: "",
            autoRequestNumber = prefs[Keys.AUTO_REQUEST_NUMBER] ?: true,
            checkNumberBeforeCreate = prefs[Keys.CHECK_NUMBER_BEFORE_CREATE] ?: true,
            createdAccountsJson = prefs[Keys.CREATED_ACCOUNTS_JSON] ?: "",
            savedHistoryJson = prefs[Keys.SAVED_HISTORY_JSON] ?: "",
            hideTelegramDialog = prefs[Keys.HIDE_TELEGRAM_DIALOG] ?: false,
            proxyEnabled = prefs[Keys.PROXY_ENABLED] ?: false,
            proxyProtocol = prefs[Keys.PROXY_PROTOCOL] ?: "HTTP",
            proxyHost = prefs[Keys.PROXY_HOST] ?: "",
            proxyPort = prefs[Keys.PROXY_PORT] ?: 0,
            proxyUsername = prefs[Keys.PROXY_USERNAME] ?: "",
            proxyPassword = prefs[Keys.PROXY_PASSWORD] ?: "",
            proxyPoolText = prefs[Keys.PROXY_POOL_TEXT] ?: "",
            proxyRawInput = prefs[Keys.PROXY_RAW_INPUT] ?: "",
            numberCheckProxyEnabled = prefs[Keys.NUMBER_CHECK_PROXY_ENABLED] ?: false,
            autoCopyOtp = prefs[Keys.AUTO_COPY_OTP] ?: true,
            autoRefreshEnabled = prefs[Keys.AUTO_REFRESH_ENABLED] ?: true,
            createQuality = prefs[Keys.CREATE_QUALITY] ?: "MEDIUM",
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            lastNoticeId = prefs[Keys.LAST_NOTICE_ID] ?: 0L,
            dismissedNoticeId = prefs[Keys.DISMISSED_NOTICE_ID] ?: 0L,
            activeNoticesJson = prefs[Keys.ACTIVE_NOTICES_JSON] ?: "",
            noticeHistoryJson = prefs[Keys.NOTICE_HISTORY_JSON] ?: ""
        )
    }

    suspend fun saveApiKey(apiKey: String) {
        context.dataStore.edit { it[Keys.API_KEY] = apiKey.trim() }
    }

    suspend fun saveWebCount(count: Int) {
        context.dataStore.edit { it[Keys.WEB_COUNT] = count.coerceIn(1, 5) }
    }

    suspend fun saveInputRange(range: String) {
        context.dataStore.edit { it[Keys.INPUT_RANGE] = range.trim() }
    }

    suspend fun saveInputPassword(password: String) {
        context.dataStore.edit { it[Keys.INPUT_PASSWORD] = password }
    }

    suspend fun saveAutoRequestNumber(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_REQUEST_NUMBER] = enabled }
    }

    suspend fun saveCheckNumberBeforeCreate(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CHECK_NUMBER_BEFORE_CREATE] = enabled }
    }

    suspend fun saveCreatedAccountsJson(json: String) {
        context.dataStore.edit { it[Keys.CREATED_ACCOUNTS_JSON] = json }
    }

    suspend fun saveSavedHistoryJson(json: String) {
        context.dataStore.edit { it[Keys.SAVED_HISTORY_JSON] = json }
    }

    suspend fun saveHideTelegramDialog(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_TELEGRAM_DIALOG] = hide }
    }

    suspend fun saveProxyConfig(
        enabled: Boolean,
        protocol: String,
        host: String,
        port: Int,
        username: String,
        password: String,
        poolText: String,
        rawInput: String = ""
    ) {
        context.dataStore.edit {
            it[Keys.PROXY_ENABLED] = enabled
            it[Keys.PROXY_PROTOCOL] = protocol
            it[Keys.PROXY_HOST] = host.trim()
            it[Keys.PROXY_PORT] = port
            it[Keys.PROXY_USERNAME] = username.trim()
            it[Keys.PROXY_PASSWORD] = password
            it[Keys.PROXY_POOL_TEXT] = poolText
            it[Keys.PROXY_RAW_INPUT] = rawInput
        }
    }

    suspend fun saveProxyEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PROXY_ENABLED] = enabled }
    }

    suspend fun saveAutoCopyOtp(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_COPY_OTP] = enabled }
    }

    suspend fun saveAutoRefreshEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_REFRESH_ENABLED] = enabled }
    }

    suspend fun saveNumberCheckProxyEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NUMBER_CHECK_PROXY_ENABLED] = enabled }
    }

    suspend fun saveNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun saveCreateQuality(quality: String) {
        context.dataStore.edit { it[Keys.CREATE_QUALITY] = quality }
    }

    suspend fun saveNoticeState(
        lastNoticeId: Long? = null,
        dismissedNoticeId: Long? = null,
        activeNoticesJson: String? = null,
        noticeHistoryJson: String? = null
    ) {
        context.dataStore.edit { prefs ->
            if (lastNoticeId != null) {
                prefs[Keys.LAST_NOTICE_ID] = lastNoticeId
            }
            if (dismissedNoticeId != null) {
                prefs[Keys.DISMISSED_NOTICE_ID] = dismissedNoticeId
            }
            if (activeNoticesJson != null) {
                prefs[Keys.ACTIVE_NOTICES_JSON] = activeNoticesJson
            }
            if (noticeHistoryJson != null) {
                prefs[Keys.NOTICE_HISTORY_JSON] = noticeHistoryJson
            }
        }
    }
}
