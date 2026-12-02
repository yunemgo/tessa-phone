package com.yunus.tessa

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Hızlı ayar kutucuğu "Tessa". Dokununca bağlantıyı açar/kapatır (kapatma = bildirimdeki "Uygulamayı kapat"),
 * alt yazıda durum: Bağlı / Bağlanıyor / Kapalı / Eşleşmedi. Uzun basınca uygulama açılır (QS_TILE_PREFERENCES).
 * Dokununca kutucuk servisi beklemeden hedef duruma geçer ("Açılıyor..." / "Kapanıyor..."); geçiş servis
 * hedefe varınca (bağlandı / durdu) ya da en geç 5 sn sonra biter. İlk 3 sn'deki ek dokunuşlar yok sayılır.
 */
class TessaTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        live = this
        update()
    }

    override fun onStopListening() {
        if (live === this) live = null
        super.onStopListening()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        Prefs.setTileAdded(this, true)
        update()
    }

    override fun onTileRemoved() {
        super.onTileRemoved()
        Prefs.setTileAdded(this, false)
    }

    override fun onClick() {
        super.onClick()
        if (Prefs.token(this).isEmpty()) {
            openApp()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now < lockUntil) {
            // Geçiş sürüyor: art arda basmalar durumu ileri geri çevirmesin
            update()
            return
        }
        val turnOn = !shownOn(this, now)
        target = turnOn
        lockUntil = now + LOCK_MS
        deadline = now + TIMEOUT_MS
        // Servisi beklemeden yeni durumu hemen göster
        update()
        // Servis 5 sn içinde hedefe varmazsa gerçek durum görünsün (tek seferlik kontrol, yoklama değil)
        val app = applicationContext
        main.postDelayed({ refresh(app) }, TIMEOUT_MS + 100)
        if (!turnOn) {
            // Bildirimdeki "Uygulamayı kapat" ile aynı: açılışta da kendiliğinden başlamaz
            Prefs.setClosed(this, true)
            try {
                startService(Intent(this, BridgeService::class.java).setAction(BridgeService.ACTION_STOP))
            } catch (e: Exception) {
                try {
                    stopService(Intent(this, BridgeService::class.java))
                } catch (x: Exception) {
                }
            }
        } else {
            Prefs.setClosed(this, false)
            try {
                startForegroundService(Intent(this, BridgeService::class.java))
            } catch (e: Exception) {
                // Sistem arka plandan başlatmaya izin vermediyse uygulama açılır, servisi o başlatır
                openApp()
            }
        }
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 5, i, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(i)
            }
        } catch (e: Exception) {
        }
    }

    private fun update() {
        val t = qsTile ?: return
        val tg = pending(this, SystemClock.elapsedRealtime())
        val on = Prefs.token(this).isNotEmpty() && (tg ?: isOn(this))
        t.label = "Tessa"
        t.subtitle = when (tg) {
            true -> "Açılıyor..."
            false -> "Kapanıyor..."
            null -> subtitle(this)
        }
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    companion object {
        private const val LOCK_MS = 3000L
        private const val TIMEOUT_MS = 5000L
        private val main = Handler(Looper.getMainLooper())

        /** Panel açıkken dinleyen kutucuk: durum değişince doğrudan yenilenir. */
        @Volatile private var live: TessaTile? = null
        /** Dokunuşla istenen durum (null: geçiş yok). */
        @Volatile private var target: Boolean? = null
        @Volatile private var lockUntil = 0L
        @Volatile private var deadline = 0L

        /** Süren geçişin hedefi; hedefe varıldıysa ya da süre dolduysa geçişi bitirip null döner. */
        private fun pending(c: Context, now: Long): Boolean? {
            val tg = target ?: return null
            val reached = if (tg) isOn(c) && State.online else !State.running
            if (reached || now >= deadline) {
                target = null
                lockUntil = 0L
                return null
            }
            return tg
        }

        /** Kutucukta görünen açık/kapalı durumu (geçiş sürüyorsa hedef). */
        private fun shownOn(c: Context, now: Long): Boolean = pending(c, now) ?: isOn(c)

        /** Bağlantı servisi çalışıyor ve kullanıcı kapatmamış. */
        fun isOn(c: Context): Boolean = State.running && !Prefs.closed(c)

        fun subtitle(c: Context): String = when {
            Prefs.token(c).isEmpty() -> "Eşleşmedi"
            !isOn(c) -> "Kapalı"
            State.status.startsWith("Eşleşme geçersiz") -> "Eşleşmedi"
            State.online -> "Bağlı"
            else -> "Bağlanıyor"
        }

        /** Durum değişince kutucuk yenilenir: panel açıksa hemen, değilse sistemden dinleme istenir. */
        fun refresh(c: Context) {
            val app = c.applicationContext
            main.post {
                val t = live
                if (t != null) {
                    t.update()
                } else {
                    try {
                        TileService.requestListeningState(app, ComponentName(app, TessaTile::class.java))
                    } catch (e: Exception) {
                    }
                }
            }
        }
    }
}
