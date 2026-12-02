package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.example.core.OtpRealtimeCoordinator

/**
 * Lightweight translucent Activity triggered by the OTP notification "Copy" action.
 * Receives window focus briefly so ClipboardManager.setPrimaryClip succeeds on Android 10–16,
 * copies the OTP, shows a Toast, and immediately finishes without disrupting the active app.
 */
class OtpCopyActivity : Activity() {

    private var copied = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val safetyFinishRunnable = Runnable {
        if (!copied) {
            copyOtpFromIntent()
        }
        finishSilently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mainHandler.postDelayed(safetyFinishRunnable, 650L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !copied) {
            copyOtpFromIntent()
            finishSilently()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(safetyFinishRunnable)
        super.onDestroy()
    }

    private fun copyOtpFromIntent() {
        if (copied) return
        copied = true
        val otp = intent?.getStringExtra(OtpNotificationHelper.EXTRA_COPY_OTP)?.trim().orEmpty()
        if (otp.isBlank()) return
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("OTP", otp))
            OtpRealtimeCoordinator.clearPendingIfMatches(otp)
            Toast.makeText(applicationContext, "OTP Copied: $otp", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun finishSilently() {
        mainHandler.removeCallbacks(safetyFinishRunnable)
        if (!isFinishing) {
            finish()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            } else {
                overridePendingTransition(0, 0)
            }
        }
    }
}
