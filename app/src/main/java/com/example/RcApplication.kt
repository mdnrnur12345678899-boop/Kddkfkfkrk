package com.example

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.example.core.AppConfigSync
import com.example.core.OtpRealtimeCoordinator
import com.example.ui.components.OtpCopyActivity

class RcApplication : Application() {

    private var resumedActivityCount = 0

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        AppConfigSync.stageAttach(base)
    }

    override fun onCreate() {
        super.onCreate()
        AppConfigSync.stageAppCreate(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {
                if (activity !is OtpCopyActivity) {
                    resumedActivityCount++
                    OtpRealtimeCoordinator.setAppForeground(resumedActivityCount > 0)
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (activity !is OtpCopyActivity) {
                    resumedActivityCount = (resumedActivityCount - 1).coerceAtLeast(0)
                    OtpRealtimeCoordinator.setAppForeground(resumedActivityCount > 0)
                }
            }

            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
