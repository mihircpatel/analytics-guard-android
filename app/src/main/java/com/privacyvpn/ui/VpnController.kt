package com.privacyvpn.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.privacyvpn.core.network.PrivacyProxyVpnService
import java.util.concurrent.atomic.AtomicBoolean

class VpnController(private val context: Context) {

    private var boundService: PrivacyProxyVpnService? = null
    private val isBound = AtomicBoolean(false)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            val binder = service as PrivacyProxyVpnService.LocalBinder
            boundService = binder.getService()
            isBound.set(true)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            boundService = null
            isBound.set(false)
        }
    }

    fun bind() {
        val intent = Intent(context, PrivacyProxyVpnService::class.java)
        context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    fun unbind() {
        if (isBound.getAndSet(false)) {
            context.unbindService(connection)
            boundService = null
        }
    }

    fun getService(): PrivacyProxyVpnService? = boundService
}
