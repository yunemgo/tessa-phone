package com.yunus.tessa

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import java.io.IOException

/** Arka planda PC'ye bağlı kalır; PC'den dosya gelince Galeri/İndirilenler'e kaydeder. */
class BridgeService : Service() {
    @Volatile private var running = false
    private var worker: Thread? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastText = ""
    private val done = LinkedHashSet<String>()

    companion object {
        const val ACTION_STOP = "com.yunus.tessa.STOP"
        const val ACTION_CANCEL = "com.yunus.tessa.CANCEL"
        const val ACTION_DISMISS = "com.yunus.tessa.DISMISS"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, BridgeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        return Notification.Builder(this, "bridge")
            .addAction(0, "Uygulamayı kapat", stop)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Tessa")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            running = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CANCEL) {
            Xfer.cancel = true
            if (!running) stopSelf()
            return if (running) START_STICKY else START_NOT_STICKY
        }
        if (intent?.action == ACTION_DISMISS) {
            Xfer.clear(this)
            if (!running) stopSelf()
            return if (running) START_STICKY else START_NOT_STICKY
        }
        Net.pin = Prefs.pin(this)
        Store.ensureChannels(this)
        val n = notification("Başlıyor...")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        if (Prefs.token(this).isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            try {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "tessa")
                wifiLock?.setReferenceCounted(false)
                wifiLock?.acquire()
            } catch (e: Exception) {
            }
            val t = Thread { loop() }
            t.isDaemon = true
            t.start()
            worker = t
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        try {
            wifiLock?.release()
        } catch (e: Exception) {
        }
        State.online = false
        super.onDestroy()
    }

    private fun setStatus(text: String, online: Boolean) {
        State.status = text
        State.online = online
        if (text != lastText) {
            lastText = text
            try {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(1, notification(text))
            } catch (e: Exception) {
            }
        }
    }

    private fun pause(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
            // servis kapanıyor
        }
    }

    private fun loop() {
        var host: String? = null
        var fails = 0
        while (running) {
            val token = Prefs.token(this)
            if (token.isEmpty()) {
                setStatus("Eşleşmedi", false)
                pause(5000)
                continue
            }
            try {
                var h = host
                if (h == null) {
                    setStatus("PC aranıyor... (Tessa açık mı, aynı ağda mısınız? Sertifika değiştiyse yeniden eşleştir)", false)
                    h = Net.resolveHost(this)
                }
                if (h == null) {
                    pause(4000)
                    continue
                }
                host = h
                val items = Net.poll(h, token)
                fails = 0
                setStatus("Bağlı: " + Prefs.pcName(this), true)
                for (item in items) receive(h, token, item)
            } catch (e: Net.AuthException) {
                host = null
                setStatus("Eşleşme geçersiz: uygulamayı açıp yeniden eşleştir", false)
                pause(10000)
            } catch (e: Exception) {
                host = null
                fails++
                setStatus("Bağlantı koptu, yeniden deneniyor...", false)
                pause(if (fails < 3) 2000L else 5000L)
            }
        }
    }

    private fun receive(host: String, token: String, item: Net.Item) {
        if (done.contains(item.id)) {
            Net.ack(host, token, item.id)
            return
        }
        var saved: android.net.Uri? = null
        val big = item.size >= Xfer.BIG
        if (big) Xfer.begin(this, false, item.name, item.size)
        try {
            Net.download(host, token, item.id) { input ->
                val src: java.io.InputStream = if (big) CountingInput(this, input) else input
                saved = Store.save(this, item.name, item.mime, src)
            }
        } catch (e: Net.CancelledException) {
            // Kullanıcı iptal etti: PC'deki kopya da düşsün, tekrar denenmesin
            try {
                Net.ack(host, token, item.id)
            } catch (x: Exception) {
            }
            Xfer.finish(this, false, "İptal edildi")
            return
        } catch (e: Exception) {
            if (big) Xfer.finish(this, false, "Kesildi, yeniden denenecek")
            throw e
        }
        val u = saved ?: throw IOException("kaydedilemedi")
        if (big) Xfer.finish(this, true, "")
        Store.notifyReceived(this, item.name, item.mime, u)
        done.add(item.id)
        if (done.size > 200) done.remove(done.first())
        Net.ack(host, token, item.id)
    }
}
