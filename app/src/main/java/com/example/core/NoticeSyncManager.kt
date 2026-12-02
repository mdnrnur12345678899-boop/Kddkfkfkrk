package com.example.core

import android.content.Context
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.NoticeItem
import com.example.data.model.RcHubResult
import com.example.data.remote.RcHubRepository
import com.example.ui.components.OtpNotificationHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections

object NoticeSyncManager {

    private val syncMutex = Mutex()
    private val notifiedNoticeIds: MutableSet<Long> = Collections.synchronizedSet(hashSetOf())

    fun encodeNotices(list: List<NoticeItem>): String {
        if (list.isEmpty()) return ""
        val arr = JSONArray()
        list.forEach { n ->
            arr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("time", n.time)
                    put("type", n.type)
                    put("text", n.text)
                }
            )
        }
        return arr.toString()
    }

    fun decodeNotices(raw: String): List<NoticeItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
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
            }
        }.getOrDefault(emptyList())
    }

    fun mergeUnseenNotices(
        existingActive: List<NoticeItem>,
        incoming: List<NoticeItem>,
        dismissedNoticeId: Long
    ): List<NoticeItem> {
        val mergedById = linkedMapOf<Long, NoticeItem>()
        (existingActive + incoming).forEach { notice ->
            if (notice.id > dismissedNoticeId) {
                val normalized = if (notice.text.isNotBlank()) {
                    notice
                } else {
                    notice.copy(text = "[${notice.type.uppercase()} Notice]")
                }
                mergedById[normalized.id] = normalized
            }
        }
        return mergedById.values
            .sortedByDescending { it.id }
            .take(20)
    }

    fun mergeNoticeHistory(
        existingHistory: List<NoticeItem>,
        incoming: List<NoticeItem>
    ): List<NoticeItem> {
        val mergedById = linkedMapOf<Long, NoticeItem>()
        (existingHistory + incoming).forEach { notice ->
            val normalized = if (notice.text.isNotBlank()) {
                notice
            } else {
                notice.copy(text = "[${notice.type.uppercase()} Notice]")
            }
            mergedById[normalized.id] = normalized
        }
        return mergedById.values
            .sortedByDescending { it.id }
            .take(50)
    }

    suspend fun pollAndNotify(
        context: Context,
        apiRepo: RcHubRepository,
        prefsRepo: UserPreferencesRepository
    ): Pair<List<NoticeItem>, List<NoticeItem>>? = syncMutex.withLock {
        val prefs = prefsRepo.userPrefsFlow.first()
        if (prefs.apiKey.isBlank()) return@withLock null

        val sinceId = prefs.lastNoticeId.coerceAtLeast(0L)
        val result = apiRepo.fetchNotices(
            baseUrl = prefs.baseUrl,
            apiKey = prefs.apiKey,
            sinceId = sinceId,
            limit = 20
        )
        if (result !is RcHubResult.Success) {
            return@withLock null
        }

        val fetched = result.data
        val freshNotices = fetched.notices
            .filter { it.id > sinceId }
            .sortedBy { it.id }

        val nextLastId = maxOf(
            sinceId,
            fetched.latestId,
            freshNotices.maxOfOrNull { it.id } ?: 0L
        )

        val currentActive = decodeNotices(prefs.activeNoticesJson)
        val mergedActive = mergeUnseenNotices(
            existingActive = currentActive,
            incoming = freshNotices,
            dismissedNoticeId = prefs.dismissedNoticeId
        )
        val currentHistory = decodeNotices(prefs.noticeHistoryJson)
        val mergedHistory = mergeNoticeHistory(currentHistory, fetched.notices)

        val unNotifiedFresh = freshNotices.filter {
            it.id > prefs.dismissedNoticeId && !notifiedNoticeIds.contains(it.id)
        }
        if (unNotifiedFresh.isNotEmpty()) {
            val toNotify = if (sinceId == 0L) {
                listOf(unNotifiedFresh.last())
            } else {
                unNotifiedFresh
            }
            unNotifiedFresh.forEach { notifiedNoticeIds.add(it.id) }
            if (prefs.notificationsEnabled) {
                toNotify.forEach { notice ->
                    OtpNotificationHelper.showNoticeNotification(
                        context = context.applicationContext,
                        noticeId = notice.id,
                        text = notice.text,
                        type = notice.type
                    )
                }
            }
        }

        val encodedActive = encodeNotices(mergedActive)
        val encodedHistory = encodeNotices(mergedHistory)
        if (nextLastId != prefs.lastNoticeId ||
            encodedActive != prefs.activeNoticesJson ||
            encodedHistory != prefs.noticeHistoryJson
        ) {
            prefsRepo.saveNoticeState(
                lastNoticeId = nextLastId,
                activeNoticesJson = encodedActive,
                noticeHistoryJson = encodedHistory
            )
        }
        return@withLock mergedActive to mergedHistory
    }

    suspend fun refreshNoticeHistory(
        context: Context,
        apiRepo: RcHubRepository,
        prefsRepo: UserPreferencesRepository
    ): Pair<List<NoticeItem>, List<NoticeItem>>? = syncMutex.withLock {
        val prefs = prefsRepo.userPrefsFlow.first()
        if (prefs.apiKey.isBlank()) return@withLock null

        val result = apiRepo.fetchNotices(
            baseUrl = prefs.baseUrl,
            apiKey = prefs.apiKey,
            sinceId = 0L,
            limit = 50
        )
        if (result !is RcHubResult.Success) {
            return@withLock null
        }

        val fetched = result.data
        val mergedHistory = mergeNoticeHistory(decodeNotices(prefs.noticeHistoryJson), fetched.notices)
        val newUnseen = fetched.notices.filter { it.id > prefs.lastNoticeId }
        val mergedActive = mergeUnseenNotices(
            existingActive = decodeNotices(prefs.activeNoticesJson),
            incoming = newUnseen,
            dismissedNoticeId = prefs.dismissedNoticeId
        )
        val nextLastId = maxOf(
            prefs.lastNoticeId,
            fetched.latestId,
            fetched.notices.maxOfOrNull { it.id } ?: 0L
        )
        if (prefs.notificationsEnabled) {
            val toNotify = newUnseen.filter {
                it.id > prefs.dismissedNoticeId && !notifiedNoticeIds.contains(it.id)
            }
            if (toNotify.isNotEmpty()) {
                toNotify.forEach { notifiedNoticeIds.add(it.id) }
                OtpNotificationHelper.showNoticeNotification(
                    context = context.applicationContext,
                    noticeId = toNotify.last().id,
                    text = toNotify.last().text,
                    type = toNotify.last().type
                )
            }
        }
        val encodedActive = encodeNotices(mergedActive)
        val encodedHistory = encodeNotices(mergedHistory)
        prefsRepo.saveNoticeState(
            lastNoticeId = nextLastId,
            activeNoticesJson = encodedActive,
            noticeHistoryJson = encodedHistory
        )
        return@withLock mergedActive to mergedHistory
    }

    suspend fun dismissAllNotices(
        prefsRepo: UserPreferencesRepository,
        currentActive: List<NoticeItem>
    ): Long = syncMutex.withLock {
        val prefs = prefsRepo.userPrefsFlow.first()
        val storedActive = decodeNotices(prefs.activeNoticesJson)
        val maxId = maxOf(
            prefs.dismissedNoticeId,
            prefs.lastNoticeId,
            currentActive.maxOfOrNull { it.id } ?: 0L,
            storedActive.maxOfOrNull { it.id } ?: 0L
        )
        prefsRepo.saveNoticeState(
            lastNoticeId = maxOf(prefs.lastNoticeId, maxId),
            dismissedNoticeId = maxId,
            activeNoticesJson = ""
        )
        return@withLock maxId
    }
}
