package com.minimikrotik.portal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class PortalService : Service() {
    companion object {
        const val ACTION_START = "com.minimikrotik.portal.START"
        const val ACTION_STOP = "com.minimikrotik.portal.STOP"
        private const val CHANNEL = "portal_channel"
        private const val NOTIF_ID = 1
    }

    private val stop = AtomicBoolean(false)
    private var net = NetInfo()
    private var started = false

    override fun onCreate() {
        super.onCreate()
        PortalConfig.init(this)
        PortalStore.init(this)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopInternal()
                stopSelf()
            }
            else -> {
                startForeground(NOTIF_ID, notification("جارٍ التشغيل..."))
                if (!started) {
                    started = true
                    Thread(::startInternal).start()
                }
            }
        }
        return START_STICKY
    }

    private fun startInternal() {
        if (!RootShell.isRoot()) {
            PortalController.update { it.copy(root = false, message = "الروت غير متاح — ثبّت Magisk وجرّب تاني") }
            updateNotification("الروت غير متاح")
            return
        }

        PortalController.update { it.copy(message = "جارٍ تجهيز الـ hotspot...") }
        NetworkInfo.startHotspot(PortalConfig.ssid)
        Thread.sleep(1500)

        net = NetworkInfo.applyGateway(NetworkInfo.detect())
        if (!net.ok) {
            PortalController.update { it.copy(message = "ما لقيتش واجهة hotspot شغالة") }
            updateNotification("ما لقيتش hotspot")
            return
        }

        NetworkInfo.applyUpstreamRouting(net.iface)
        IptablesManager.setup(net)
        stop.set(false)

        Thread { DnsServer.start(net.gateway, stop, NetworkInfo.dnsServers()) }.start()
        // توزيع عناوين DHCP على هذا الجهاز بيقوم بيه dnsmasq بتاع Android (شوف IptablesManager).
        // خادم DhcpServer لسه متاح كـ fallback للطلبات الموجّهة للمنفذ 6767، لكن من غير REDIRECT.
        Thread { PortalServer.start(stop, this) }.start()
        Thread { PortalStats.loop(stop, net) }.start()
        Thread { PortalStats.monitorHostapd(stop) }.start()

        PortalController.refresh(true)
        PortalController.update { it.copy(message = "شغال ✅ — النت من ${net.upstream}") }
        updateNotification("البوابة على ${net.gateway} — النت من ${net.upstream}")
    }

    private fun stopInternal() {
        stop.set(true)
        NetworkInfo.clearUpstreamRouting(net.iface)
        IptablesManager.cleanup(net)
        started = false
        PortalController.refresh(false)
        PortalController.update { it.copy(message = "متوقف") }
    }

    override fun onDestroy() {
        if (started) stopInternal()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW)
            channel.description = getString(R.string.channel_description)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, PortalService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Mini MikroTik")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", stopIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        try {
            androidx.core.app.NotificationManagerCompat.from(this).notify(NOTIF_ID, notification(text))
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted yet
        }
    }
}
