package com.privacyvpn

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.privacyvpn.core.database.PrivacyDatabase

class PrivacyVpnApp : Application() {

    lateinit var database: PrivacyDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = PrivacyDatabase.getInstance(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val channel = NotificationChannel(
            VPN_CHANNEL_ID,
            getString(R.string.vpn_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.vpn_channel_description)
            setShowBadge(false)
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val VPN_CHANNEL_ID = "vpn_service_channel"
        lateinit var instance: PrivacyVpnApp
            private set
    }
}
