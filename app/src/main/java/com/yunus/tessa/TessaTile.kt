package com.yunus.tessa

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Hızlı ayar kutucuğu "Tessa". Dokununca bağlantıyı açar/kapatır (kapatma = bildirimdeki "Uygulamayı kapat"),
 * alt yazıda durum: Bağlı / Bağlanıyor / Kapalı / Eşleşmedi. Uzun basınca uygulama açılır (QS_TILE_PREFERENCES).
 */
class TessaTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        update()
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
        if (isOn(this)) {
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
        update()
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
        val on = Prefs.token(this).isNotEmpty() && isOn(this)
        t.label = "Tessa"
        t.subtitle = subtitle(this)
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    companion object {
        /** Bağlantı servisi çalışıyor ve kullanıcı kapatmamış. */
        fun isOn(c: Context): Boolean = State.running && !Prefs.closed(c)

        fun subtitle(c: Context): String = when {
            Prefs.token(c).isEmpty() -> "Eşleşmedi"
            !isOn(c) -> "Kapalı"
            State.status.startsWith("Eşleşme geçersiz") -> "Eşleşmedi"
            State.online -> "Bağlı"
            else -> "Bağlanıyor"
        }

        /** Durum değişince kutucuk (panel açıksa) kendini yeniler. */
        fun refresh(c: Context) {
            try {
                TileService.requestListeningState(c, ComponentName(c, TessaTile::class.java))
            } catch (e: Exception) {
            }
        }
    }
}
