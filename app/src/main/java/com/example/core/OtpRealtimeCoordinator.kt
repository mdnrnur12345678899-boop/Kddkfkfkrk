package com.example.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.data.model.OtpHistoryItem
import com.example.ui.components.OtpNotificationHelper
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class PendingOtpCopy(
    val otp: String,
    val number: String
)

data class OtpDeliveryResult(
    val notified: Boolean,
    val copiedNow: Boolean,
    val queuedForForegroundCopy: Boolean
)

/**
 * Coordinates instant OTP notifications and clipboard auto-copy across both
 * MainViewModel (foreground / active session) and BackgroundWorkspaceService (minimized).
 */
object OtpRealtimeCoordinator {

    private const val DUPLICATE_WINDOW_MS = 10 * 60 * 1000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val seenHistoryKeys: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())
    private val notifiedTimestamps = ConcurrentHashMap<String, Long>()
    private val pendingOtpCopy = AtomicReference<PendingOtpCopy?>(null)

    @Volatile
    var hasHistoryBaseline: Boolean = false

    private val appForeground = AtomicBoolean(false)
    private val windowFocused = AtomicBoolean(false)
    private val viewModelActive = AtomicBoolean(false)

    fun setAppForeground(inForeground: Boolean) {
        appForeground.set(inForeground)
        if (!inForeground) {
            windowFocused.set(false)
        }
    }

    fun setWindowFocused(focused: Boolean) {
        windowFocused.set(focused)
    }

    fun isAppInForeground(): Boolean = appForeground.get()

    fun setViewModelActive(active: Boolean) {
        viewModelActive.set(active)
    }

    fun isViewModelActive(): Boolean = viewModelActive.get()

    fun buildHistoryItemKey(item: OtpHistoryItem): String {
        val digits = item.number.filter { it.isDigit() }
        val cleanOtp = item.otp.trim()
        val rawId = item.otpId.trim()
        val isSyntheticIndexId = rawId.isBlank() || Regex("^\\d+_\\d+$").matches(rawId)
        return if (!isSyntheticIndexId) {
            "id:$rawId:$cleanOtp"
        } else {
            "num:$digits|otp:$cleanOtp|t:${item.time}"
        }
    }

    fun markHistorySeen(keys: Collection<String>) {
        synchronized(seenHistoryKeys) {
            seenHistoryKeys.addAll(keys)
            if (seenHistoryKeys.size > 500) {
                val excess = seenHistoryKeys.size - 300
                val iter = seenHistoryKeys.iterator()
                var removed = 0
                while (iter.hasNext() && removed < excess) {
                    iter.next()
                    iter.remove()
                    removed++
                }
            }
        }
    }

    fun isHistoryKeySeen(key: String): Boolean = seenHistoryKeys.contains(key)

    fun markNotifiedIfNew(number: String, otp: String): Boolean {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) return false
        val digits = number.filter { it.isDigit() }
        val dedupeKey = "${digits}_$cleanOtp"
        val now = System.currentTimeMillis()
        val prev = notifiedTimestamps[dedupeKey]
        if (prev != null && (now - prev) < DUPLICATE_WINDOW_MS) {
            return false
        }
        notifiedTimestamps[dedupeKey] = now
        if (notifiedTimestamps.size > 300) {
            val cutoff = now - DUPLICATE_WINDOW_MS
            notifiedTimestamps.entries.removeIf { it.value < cutoff }
        }
        return true
    }

    fun clearPendingIfMatches(otp: String) {
        val clean = otp.trim()
        val current = pendingOtpCopy.get() ?: return
        if (current.otp == clean) {
            pendingOtpCopy.compareAndSet(current, null)
        }
    }

    fun peekPendingOtpCopy(): PendingOtpCopy? = pendingOtpCopy.get()

    /**
     * Attempts to copy [otp] to clipboard immediately on the Main thread.
     * On Android 10+ (API 29+), if the app lacks foreground window focus,
     * queues [pendingOtpCopy] so it is automatically copied the instant the app regains focus.
     */
    fun tryCopyOtp(context: Context, otp: String, number: String): Boolean {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) return false
        val formattedNumber = number.ifBlank { "Account" }

        val copiedOnMain = writeClipboardSafe(context.applicationContext, cleanOtp)
        val canWriteReliably = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appForeground.get() && windowFocused.get() && copiedOnMain
        } else {
            copiedOnMain
        }

        if (canWriteReliably) {
            clearPendingIfMatches(cleanOtp)
            return true
        }

        // Queue for guaranteed copy as soon as MainActivity has window focus
        pendingOtpCopy.set(PendingOtpCopy(otp = cleanOtp, number = formattedNumber))
        return copiedOnMain && appForeground.get()
    }

    fun flushPendingOtpCopy(context: Context): PendingOtpCopy? {
        val pending = pendingOtpCopy.get() ?: return null
        val copied = writeClipboardSafe(context.applicationContext, pending.otp)
        return if (copied) {
            pendingOtpCopy.compareAndSet(pending, null)
            pending
        } else {
            null
        }
    }

    fun deliverOtpAlert(
        context: Context,
        number: String,
        otp: String,
        service: String = "",
        autoCopyEnabled: Boolean = true,
        forceNotifyEvenIfDuplicate: Boolean = false,
        showSystemNotification: Boolean = true
    ): OtpDeliveryResult {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) {
            return OtpDeliveryResult(notified = false, copiedNow = false, queuedForForegroundCopy = false)
        }
        val shouldDeliver = markNotifiedIfNew(number, cleanOtp) || forceNotifyEvenIfDuplicate
        if (!shouldDeliver) {
            return OtpDeliveryResult(notified = false, copiedNow = false, queuedForForegroundCopy = false)
        }

        val appCtx = context.applicationContext
        val copiedNow = if (autoCopyEnabled) {
            tryCopyOtp(appCtx, cleanOtp, number)
        } else {
            false
        }
        val queued = autoCopyEnabled && pendingOtpCopy.get()?.otp == cleanOtp

        if (showSystemNotification) {
            OtpNotificationHelper.showOtpNotification(
                context = appCtx,
                number = number,
                otp = cleanOtp,
                service = service,
                copiedToClipboard = copiedNow
            )
        }

        return OtpDeliveryResult(
            notified = showSystemNotification,
            copiedNow = copiedNow,
            queuedForForegroundCopy = queued
        )
    }

    private fun writeClipboardSafe(context: Context, text: String): Boolean {
        if (text.isBlank()) return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return performClipboardWrite(context, text)
        }
        var result = false
        val latch = java.util.concurrent.CountDownLatch(1)
        mainHandler.post {
            try {
                result = performClipboardWrite(context, text)
            } finally {
                latch.countDown()
            }
        }
        runCatching { latch.await(400L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        return result
    }

    private fun performClipboardWrite(context: Context, text: String): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("OTP", text))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && appForeground.get() && windowFocused.get()) {
                val verified = cm.primaryClip?.getItemAt(0)?.text?.toString()
                verified == null || verified == text
            } else {
                true
            }
        }.getOrDefault(false)
    }
}
