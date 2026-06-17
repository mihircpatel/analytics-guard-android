package com.privacyvpn.core.network

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.net.VpnService.Builder
import android.os.Binder
import android.os.IBinder
import android.system.OsConstants
import com.privacyvpn.core.database.PrivacyDatabase
import com.privacyvpn.core.network.notification.VpnNotificationManager
import com.privacyvpn.core.network.tun.IpHeader
import com.privacyvpn.core.network.tun.PacketMultiplexer
import com.privacyvpn.core.network.tun.TunInterface
import kotlinx.coroutines.*
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class PrivacyProxyVpnService : VpnService() {

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            handleCriticalError("ServiceScope", throwable)
        }
    )
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val tunInterface = AtomicReference<TunInterface?>(null)
    private val multiplexer = AtomicReference<PacketMultiplexer?>(null)

    private lateinit var notificationManager: VpnNotificationManager

    inner class LocalBinder : Binder() {
        fun getService(): PrivacyProxyVpnService = this@PrivacyProxyVpnService
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = VpnNotificationManager(this)
        notificationManager.createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!isRunning.get()) {
                    startVpn()
                }
            }
            ACTION_STOP -> {
                stopVpn()
            }
            ACTION_RECOVER -> {
                if (isRunning.get()) {
                    recoverVpn()
                }
            }
            ACTION_PAUSE -> {
                if (isRunning.get()) {
                    pauseVpn()
                }
            }
        }
        return START_STICKY_COMPATIBILITY
    }

    override fun onBind(intent: Intent?): IBinder? {
        if (intent?.action == SERVICE_INTERFACE) {
            return super.onBind(intent)
        }
        return binder
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startVpn() {
        if (isRunning.getAndSet(true)) return

        try {
            val builder = buildVpnInterface()
            val tunFd = builder.establish()

            if (tunFd == null) {
                handleCriticalError("TUN", IllegalStateException("Failed to establish VPN interface"))
                isRunning.set(false)
                return
            }

            val tun = TunInterface(tunFd)
            val mux = PacketMultiplexer(this@PrivacyProxyVpnService)

            tunInterface.set(tun)
            multiplexer.set(mux)

            startForeground(
                VpnNotificationManager.NOTIFICATION_ID,
                notificationManager.buildNotification()
            )

            serviceScope.launch {
                runVpnLoop(tun, mux)
            }

            notificationManager.updateNotification("VPN Active", "Monitoring analytics traffic")
        } catch (e: Exception) {
            handleCriticalError("VPN Start", e)
            isRunning.set(false)
        }
    }

    private fun buildVpnInterface(): VpnService.Builder {
        val builder = Builder()

        val vpnAddress = InetAddress.getByAddress(
            byteArrayOf(10, 0, 0, 2)
        )

        builder.addAddress(vpnAddress, 24)
        builder.addRoute("0.0.0.0", 0)

        val dns1 = InetAddress.getByAddress(
            byteArrayOf(8, 8, 8, 8)
        )
        val dns2 = InetAddress.getByAddress(
            byteArrayOf(8, 8, 4, 4)
        )
        builder.addDnsServer(dns1)
        builder.addDnsServer(dns2)

        builder.setSession("AnalyticsGuard VPN")
        builder.setMtu(1500)

        val mainIntent = Intent(this@PrivacyProxyVpnService, PrivacyProxyVpnService::class.java)
        mainIntent.action = ACTION_STOP
        val pendingIntent = PendingIntent.getService(
            this, 0, mainIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        builder.setConfigureIntent(pendingIntent)

        try {
            builder.setBlocking(true)
        } catch (_: Exception) {
            // setBlocking is API 29+; fallback
        }

        return builder
    }

    @Suppress("BlockingMethodInNonBlockingContext")
    private suspend fun runVpnLoop(tun: TunInterface, mux: PacketMultiplexer) {
        withContext(Dispatchers.IO) {
            val buffer = ByteArray(65535)
            while (isRunning.get() && !isPaused.get()) {
                try {
                    val readBytes = tun.read(buffer)
                    if (readBytes < 0) {
                        delay(100)
                        continue
                    }

                    val packet = buffer.copyOf(readBytes)
                    processPacket(packet, mux)
                } catch (e: java.io.IOException) {
                    if (isRunning.get()) {
                        handleRecoverableError("TUN Read", e)
                        delay(500)
                    }
                    break
                } catch (e: Exception) {
                    handleRecoverableError("Packet Processing", e)
                }
            }
        }
    }

    private fun processPacket(packet: ByteArray, mux: PacketMultiplexer) {
        try {
            val ipHeader = IpHeader.parse(packet)
            if (!isAnalyticsTraffic(ipHeader)) {
                mux.forwardRaw(packet)
                return
            }
            mux.multiplex(packet, ipHeader)
        } catch (e: Exception) {
            handleRecoverableError("Process packet", e)
            mux.forwardRaw(packet)
        }
    }

    private fun isAnalyticsTraffic(header: IpHeader): Boolean {
        val destIp = header.destinationAddress?.hostAddress ?: return false
        return ANALYTICS_IPS.any { destIp.contains(it) } ||
                ANALYTICS_DOMAINS.any { destIp.contains(it) }
    }

    private fun stopVpn() {
        if (!isRunning.getAndSet(false)) return

        try {
            multiplexer.getAndSet(null)?.shutdown()
            tunInterface.getAndSet(null)?.close()
        } catch (e: Exception) {
            handleRecoverableError("VPN Stop", e)
        }

        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } catch (e: Exception) {
            // service may already be destroyed
        }
    }

    private fun recoverVpn() {
        serviceScope.launch {
            try {
                stopVpn()
                delay(1000)
                startVpn()
            } catch (e: Exception) {
                handleCriticalError("Recovery", e)
            }
        }
    }

    private fun pauseVpn() {
        isPaused.set(true)
        notificationManager.updateNotification("VPN Paused", "Awaiting resources")
    }

    private fun handleRecoverableError(context: String, throwable: Throwable) {
        logAudit(context, "RECOVERABLE", throwable.message ?: "No message")
    }

    private fun handleCriticalError(context: String, throwable: Throwable) {
        logAudit(context, "CRITICAL", throwable.message ?: "No message")
    }

    private fun logAudit(context: String, severity: String, message: String) {
        try {
            val db = PrivacyDatabase.getInstance(this)
            val dao = db.auditLogDao()
            val entry = com.privacyvpn.core.database.entity.AuditLogEntry(
                timestamp = System.currentTimeMillis(),
                context = context,
                severity = severity,
                message = message
            )
            serviceScope.launch {
                dao.insert(entry)
            }
        } catch (_: Exception) {
            // last resort: silently drop audit entry
        }
    }

    companion object {
        const val ACTION_START = "com.privacyvpn.action.START"
        const val ACTION_STOP = "com.privacyvpn.action.STOP"
        const val ACTION_RECOVER = "com.privacyvpn.action.RECOVER"
        const val ACTION_PAUSE = "com.privacyvpn.action.PAUSE"

        private val ANALYTICS_IPS = listOf(
            "google-analytics",
            "analytics",
            "app-measurement",
            "doubleclick",
            "googlesyndication",
            "facebook.com/tr",
            "adsystem",
            "adservice"
        )

        private val ANALYTICS_DOMAINS = listOf(
            "google-analytics.com",
            "analytics.google.com",
            "app-measurement.com",
            "googletagmanager.com",
            "doubleclick.net",
            "adservice.google.com",
            "adsystem.com"
        )
    }
}
