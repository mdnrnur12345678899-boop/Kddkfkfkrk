package com.example.ui.components

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object OtpNotificationHelper {
    private const val CHANNEL_ID = "rchub_otp_alerts"
    private const val CHANNEL_NAME = "OTP Alerts"
    private const val NOTICE_CHANNEL_ID = "rchub_notice_alerts"
    private const val NOTICE_CHANNEL_NAME = "Official Notices"

    const val EXTRA_COPY_OTP = "extra_copy_otp"
    const val EXTRA_COPY_NUMBER = "extra_copy_number"
    const val EXTRA_NOTICE_ID = "extra_notice_id"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Instant notifications when an OTP code arrives"
                    enableVibration(true)
                    enableLights(true)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(NOTICE_CHANNEL_ID) == null) {
                val noticeChannel = NotificationChannel(
                    NOTICE_CHANNEL_ID,
                    NOTICE_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Instant notifications when an official notice is posted"
                    enableVibration(true)
                    enableLights(true)
                }
                manager.createNotificationChannel(noticeChannel)
            }
        }
    }

    fun showOtpNotification(
        context: Context,
        number: String,
        otp: String,
        service: String = "",
        copiedToClipboard: Boolean = false
    ) {
        val cleanOtp = otp.trim()
        if (cleanOtp.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val formattedNumber = number.trim().ifBlank { "Account" }
        val notifKey = "${formattedNumber.filter { it.isDigit() }}_$cleanOtp"
        val notifId = notifKey.hashCode()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_COPY_OTP, cleanOtp)
            putExtra(EXTRA_COPY_NUMBER, formattedNumber)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val copyIntent = Intent(context, OtpCopyActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
            putExtra(EXTRA_COPY_OTP, cleanOtp)
            putExtra(EXTRA_COPY_NUMBER, formattedNumber)
        }
        val copyPendingIntent = PendingIntent.getActivity(
            context,
            notifId xor 0x5A5A5A5A,
            copyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (copiedToClipboard) {
            "OTP Copied: $cleanOtp"
        } else {
            "OTP Received: $cleanOtp"
        }
        val servicePart = service.trim().takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
        val summaryLine = if (copiedToClipboard) {
            "Auto-copied to clipboard • $formattedNumber$servicePart"
        } else {
            "Number: $formattedNumber$servicePart • Tap Copy"
        }
        val bigText = buildString {
            append("OTP: $cleanOtp\n")
            append("Number: $formattedNumber")
            if (service.isNotBlank()) {
                append("\nService: ${service.trim()}")
            }
            append(
                if (copiedToClipboard) "\nStatus: Automatically copied to clipboard"
                else "\nTap notification or Copy to copy OTP"
            )
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_otp_notification)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(R.drawable.ic_otp_notification, "Copy $cleanOtp", copyPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun showNoticeNotification(
        context: Context,
        noticeId: Long,
        text: String,
        type: String = "text"
    ) {
        val cleanText = text.trim().ifBlank { "New ${type.uppercase()} notice received" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannel(context)

        val notifId = ("notice_$noticeId").hashCode()
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NOTICE_ID, noticeId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cleanType = type.trim().lowercase()
        val title = if (cleanType.isBlank() || cleanType == "text") {
            "New Official Notice"
        } else {
            "New Notice • ${cleanType.uppercase()}"
        }

        val notification = NotificationCompat.Builder(context, NOTICE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_otp_notification)
            .setContentTitle(title)
            .setContentText(cleanText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cleanText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }
}
