package com.nikakvo.phonedrive

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.nikakvo.phonedrive.data.Prefs
import com.nikakvo.phonedrive.data.RootTmp
import com.nikakvo.phonedrive.root.RootShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PhoneDriveApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        RootTmp.dir = cacheDir.absolutePath
        RootShell.init()
        prefs = Prefs(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_HOSTING, getString(R.string.channel_hosting), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.channel_hosting_desc); setShowBadge(false) }
        )
    }

    companion object {
        const val CHANNEL_HOSTING = "hosting"
        lateinit var instance: PhoneDriveApp
            private set
        lateinit var prefs: Prefs
            private set
        /** Lives as long as the process; used for work that must finish even if the screen closes. */
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
