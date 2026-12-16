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
    private var shots: ShotWatcher? = null

    companion object {
        const val ACTION_STOP = "com.yunus.tessa.STOP"
        const val ACTION_CANCEL = "com.yunus.tessa.CANCEL"
        const val ACTION_DISMISS = "com.yunus.tessa.DISMISS"
        const val ACTION_SEND = "com.yunus.tessa.SEND_FILES"
        /** Ayarlar'da "Ekran görüntülerini otomatik gönder" ya da izin değişti: izlemeyi yeniden değerlendir. */
        const val ACTION_SHOTS = "com.yunus.tessa.SHOTS"

        /**
         * Gönderilecek dosyaları servise taşıyan Intent. Kopyalanmamış (doğrudan) dosyaların adresleri ClipData'ya
         * okuma izniyle konur: izin servis çalıştıkça geçerli kalır, paylaşım ekranı kapansa da dosya okunabilir.
         */
        fun sendIntent(ctx: Context, items: List<Outgoing>, pdf: Boolean): Intent {
            val i = Intent(ctx, BridgeService::class.java).setAction(ACTION_SEND)
            i.putExtra("names", items.map { it.name }.toTypedArray())
            i.putExtra("sizes", items.map { it.size }.toLongArray())
            i.putExtra("paths", items.map { it.file?.absolutePath ?: "" }.toTypedArray())
            i.putExtra("origins", items.map { it.origin?.toString() ?: "" }.toTypedArray())
            i.putExtra("pdf", pdf)
            var clip: android.content.ClipData? = null
            for (it in items) {
                val u = it.uri ?: continue
                val c = clip
                if (c == null) clip = android.content.ClipData.newRawUri("tessa", u) else c.addItem(android.content.ClipData.Item(u))
            }
            if (clip != null) {
                i.clipData = clip
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return i
        }

        /** sendIntent'in tersi: doğrudan dosyalar ClipData'dan sırayla alınır. */
        private fun itemsOf(i: Intent): List<Outgoing> {
            val names = i.getStringArrayExtra("names") ?: return emptyList()
            val sizes = i.getLongArrayExtra("sizes") ?: return emptyList()
            val paths = i.getStringArrayExtra("paths") ?: return emptyList()
            val origins = i.getStringArrayExtra("origins")
            fun originOf(n: Int): android.net.Uri? =
                if (origins != null && n < origins.size && origins[n].isNotEmpty()) android.net.Uri.parse(origins[n]) else null
            val clip = i.clipData
            var k = 0
            val out = ArrayList<Outgoing>()
            for (n in names.indices) {
                if (n >= sizes.size || n >= paths.size) break
                if (paths[n].isNotEmpty()) {
                    out.add(Outgoing(names[n], sizes[n], java.io.File(paths[n]), null, originOf(n)))
                } else {
                    val u = if (clip != null && k < clip.itemCount) clip.getItemAt(k++).uri else null
                    if (u != null) out.add(Outgoing(names[n], sizes[n], null, u, originOf(n) ?: u))
                }
            }
            return out
        }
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
        // Doğrudan Activity açar (servis/receiver üzerinden değil): Android 12+ "trampoline" kısıtına takılmaz
        val send = PendingIntent.getActivity(
            this, 2, Intent(this, SendActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        return Notification.Builder(this, "bridge")
            .addAction(0, "Uygulamayı kapat", stop)
            .addAction(0, "Dosya gönder", send)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Tessa")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // Kullanıcı kapattı: uygulama tekrar açılana kadar (telefon açılışı dahil) kendiliğinden başlama
            Prefs.setClosed(this, true)
            shutdown(true)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_SEND) {
            // Paylaş menüsünden gelen dosyalar: servis ön planda olduğu için gönderim yarıda kesilmez.
            // Sonra aşağıda servis (çalışmıyorsa) normal şekilde başlar.
            val items = itemsOf(intent)
            val pdf = intent.getBooleanExtra("pdf", false)
            if (items.isNotEmpty()) {
                val t = Thread { Sender.sendFiles(this, items, pdf) }
                t.isDaemon = true
                t.start()
            }
        }
        if (intent?.action == ACTION_SHOTS) {
            if (running) shots?.refresh() else stopSelf()
            return if (running) START_STICKY else START_NOT_STICKY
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
        // Zaten çalışıyorsa (ör. Paylaş menüsünden dosya geldi) bildirimdeki durum metni "Başlıyor..."ya dönmesin
        val n = notification(if (running && lastText.isNotEmpty()) lastText else "Başlıyor...")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        if (Prefs.token(this).isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (Prefs.closed(this)) {
            // Kullanıcı kapatmıştı ve uygulamayı açmadı: başlama (startForeground yukarıda zorunlu olduğu için çağrıldı)
            shutdown(true)
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            State.running = true
            TessaTile.refresh(this)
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
            // Yeni ekran görüntülerini izle (ayar açık ve tam erişim varsa); sistem haber verir, ek pil harcamaz
            val w = ShotWatcher(applicationContext)
            shots = w
            w.refresh()
        }
        return START_STICKY
    }

    /** Döngüyü, bekleyen bağlantıyı ve WifiLock'u bırakır. Servis her durduğunda çağrılır. */
    private fun stopWork() {
        running = false
        shots?.stop()
        shots = null
        Net.abortPoll()          // 40 sn'lik bekleyen poll'u hemen kes
        worker?.interrupt()      // bekleme (sleep) varsa uyandır
        worker = null
        try {
            wifiLock?.release()
        } catch (e: Exception) {
        }
        wifiLock = null
        State.online = false
        State.running = false
        TessaTile.refresh(this)
    }

    /**
     * Servisi tamamen durdurur. [userClosed]: kullanıcı kapattı; süren aktarım iptal edilir ve
     * bildirim çubuğunda hiçbir Tessa bildirimi kalmaz.
     */
    private fun shutdown(userClosed: Boolean) {
        if (userClosed && Xfer.state == 1) Xfer.cancel = true
        stopWork()
        State.status = "Kapalı"
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (userClosed) {
            try {
                (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(1)
            } catch (e: Exception) {
            }
            Xfer.clear(this)
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopWork()
        super.onDestroy()
    }

    private fun setStatus(text: String, online: Boolean) {
        // Servis durduktan sonra döngüden gelen son hata bildirimi geri getirmesin
        if (!running) return
        State.status = text
        State.online = online
        if (text != lastText) {
            lastText = text
            TessaTile.refresh(this)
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
                // PC cevap verdi (sabitlenmiş sertifikayla): uzun bekleyen poll dönmeden "Bağlı" say, Paylaş akışı beklemesin
                setStatus("Bağlı: " + Prefs.pcName(this), true)
                val items = Net.poll(h, token)
                fails = 0
                setStatus("Bağlı: " + Prefs.pcName(this), true)
                for (item in items) {
                    if (!running) break
                    receive(h, token, item)
                }
            } catch (e: Net.AuthException) {
                if (!running) break
                host = null
                setStatus("Eşleşme geçersiz: uygulamayı açıp yeniden eşleştir", false)
                pause(10000)
            } catch (e: Exception) {
                if (!running) break   // kapat'a basıldı: kesilen bağlantı "koptu" sayılmaz, yeniden denenmez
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
        val text = item.text
        if (text != null) {
            // PC'den metin: dosya indirilmez, "Metin geldi" bildirimi (Kopyala, bağlantıysa Aç) ve Geçmiş
            val hid = History.add(this, true, "Metin", "text/plain", text.toByteArray(Charsets.UTF_8).size.toLong(), null, text)
            if (running) TextIn.notify(this, hid, text)
            done.add(item.id)
            if (done.size > 200) done.remove(done.first())
            Net.ack(host, token, item.id)
            return
        }
        // Dönüştürme isteğinin sonucu (Tessa Win v30+): hata ise dosya yok; iptal edilen işin sonucu kaydedilmez
        val conv = item.conv
        if (conv != null && (item.err != null || Conv.isCanceled(conv))) {
            item.err?.let { Conv.onRemoteError(conv, it) }
            done.add(item.id)
            if (done.size > 200) done.remove(done.first())
            Net.ack(host, token, item.id)
            return
        }
        var saved: android.net.Uri? = null
        // Uygulamadaki aktarım kartı her boyutta; ilerleme bildirimi sadece 100 MB ve üstünde
        val big = item.size >= Xfer.BIG
        Xfer.begin(this, false, item.name, item.size, false, big)
        try {
            Net.download(host, token, item.id) { input ->
                saved = Store.save(this, item.name, item.mime, CountingInput(this, input), videoToMovies = conv == null)
            }
        } catch (e: Net.CancelledException) {
            // Kullanıcı iptal etti: PC'deki kopya da düşsün, tekrar denenmesin
            try {
                Net.ack(host, token, item.id)
            } catch (x: Exception) {
            }
            // Uygulama kapatıldıysa "İptal edildi" bildirimi de kalmasın
            if (running) Xfer.finish(this, false, "İptal edildi") else Xfer.clear(this)
            return
        } catch (e: Exception) {
            if (running) Xfer.finish(this, false, "Kesildi, yeniden denenecek") else Xfer.clear(this)
            throw e
        }
        val u = saved ?: throw IOException("kaydedilemedi")
        if (running) Xfer.finish(this, true, "") else Xfer.clear(this)
        try {
            History.add(this, true, item.name, item.mime, item.size, u.toString(), null, conv = conv != null)
        } catch (x: Exception) {
        }
        // Dosya kaydedildi; uygulama kapatıldıysa bildirim çubuğuna bir şey koyma
        val alerted = running && Notif.incomingAlerts(this)
        if (conv != null) Conv.onRemoteResult(conv, item.name, item.mime, u, item.cn)
        if (running) Store.notifyReceived(this, item.name, item.mime, u, if (conv != null) "Dönüştürüldü" else "PC'den geldi")
        // Bildirim kullanıcıya ulaşamadıysa uygulama açılınca özet gösterilsin; hata kaydı/ack'i bozmasın
        if (!alerted) {
            try {
                Prefs.addMissed(this, item.name, item.mime, u.toString())
            } catch (e: Exception) {
            }
        }
        done.add(item.id)
        if (done.size > 200) done.remove(done.first())
        Net.ack(host, token, item.id)
    }
}
