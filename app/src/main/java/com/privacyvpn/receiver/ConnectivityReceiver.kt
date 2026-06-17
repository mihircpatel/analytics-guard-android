package com.privacyvpn.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import com.privacyvpn.core.network.PrivacyProxyVpnService
import java.util.concurrent.atomic.AtomicReference

class ConnectivityReceiver : BroadcastReceiver() {

    private val recoveryAttempts = AtomicReference(RecoveryState())

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ConnectivityManager.CONNECTIVITY_ACTION -> {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                @Suppress("DEPRECATION")
                val activeNetwork = cm.activeNetworkInfo
                if (activeNetwork != null && activeNetwork.isConnected) {
                    handleConnectivityRestored(context)
                }
            }
            Intent.ACTION_DEVICE_STORAGE_LOW -> {
                handleStorageLow(context)
            }
        }
    }

    private fun handleConnectivityRestored(context: Context) {
        val state = recoveryAttempts.get()
        if (state.shouldRecover()) {
            val intent = Intent(context, PrivacyProxyVpnService::class.java)
            intent.action = PrivacyProxyVpnService.ACTION_RECOVER
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            try {
                context.startService(intent)
                recoveryAttempts.set(state.increment())
            } catch (_: Exception) {
                recoveryAttempts.set(RecoveryState())
            }
        }
    }

    private fun handleStorageLow(context: Context) {
        val intent = Intent(context, PrivacyProxyVpnService::class.java)
        intent.action = PrivacyProxyVpnService.ACTION_PAUSE
        try {
            context.startService(intent)
        } catch (_: Exception) {
            // best-effort pause
        }
    }

    private data class RecoveryState(
        val attemptCount: Int = 0,
        private val maxAttempts: Int = 3
    ) {
        fun shouldRecover(): Boolean = attemptCount < maxAttempts
        fun increment(): RecoveryState = copy(attemptCount = attemptCount + 1)
    }
}
