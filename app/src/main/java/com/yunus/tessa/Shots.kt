package com.yunus.tessa

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore

/**
 * Ekran görüntüleri: "Son ekran görüntüsü" butonu ve "Ekran görüntülerini otomatik gönder" ayarı.
 * Okumak için Fotoğraflar izni gerekir. Android 14+'ta "Sadece seçili fotoğraflar" izni verilirse yeni ekran görüntüleri
 * görünmez (PARTIAL): bu durumda ayarın altında "Tam erişim gerekiyor" uyarısı çıkar.
 */
object Shots {
    enum class Access { FULL, PARTIAL, NONE }

    private const val USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

    private fun mainPerm(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    /** İzin penceresinde istenecek izinler. Android 14+'ta "seçili fotoğraflar" seçeneğini doğru algılamak için ikisi birlikte. */
    fun perms(): Array<String> =
        if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, USER_SELECTED) else arrayOf(mainPerm())

    fun access(ctx: Context): Access {
        if (ctx.checkSelfPermission(mainPerm()) == PackageManager.PERMISSION_GRANTED) return Access.FULL
        if (Build.VERSION.SDK_INT >= 34 && ctx.checkSelfPermission(USER_SELECTED) == PackageManager.PERMISSION_GRANTED) return Access.PARTIAL
        return Access.NONE
    }

    class Shot(val id: Long, val uri: Uri, val name: String, val size: Long, val addedSec: Long)

    /** En yeni ekran görüntüsü (yoksa ya da izin yoksa null). Arka planda çağır. */
    fun latest(ctx: Context): Shot? {
        try {
            val col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val proj = arrayOf(
                MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED
            )
            val sel = "(" + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ?) AND " +
                MediaStore.MediaColumns.IS_PENDING + " = 0"
            val args = arrayOf("%Screenshot%", "Screenshot%")
            ctx.contentResolver.query(col, proj, sel, args, MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use { c ->
                if (c.moveToFirst()) {
                    val id = c.getLong(0)
                    return Shot(
                        id, Uri.withAppendedPath(col, id.toString()),
                        c.getString(1) ?: "Ekran_goruntusu_$id.png", c.getLong(2), c.getLong(3)
                    )
                }
            }
        } catch (e: Exception) {
        }
        return null
    }
}

/**
 * Bağlantı servisi çalışırken yeni ekran görüntülerini izler (sistem haber verir; ek döngü/uyanma yok, pil harcamaz).
 * Yeni bir ekran görüntüsü olunca PC'ye gönderir. Aynı görüntü iki kez gitmez (Prefs.lastShot).
 */
class ShotWatcher(private val ctx: Context) {
    private val h = Handler(Looper.getMainLooper())
    private var obs: ContentObserver? = null

    /** Ayara ve izne göre izlemeyi açar/kapatır. */
    fun refresh() {
        val want = Prefs.autoShot(ctx) && Shots.access(ctx) == Shots.Access.FULL
        if (want && obs == null) {
            val o = object : ContentObserver(h) {
                override fun onChange(selfChange: Boolean) {
                    // Kaydedilirken birkaç kez haber gelir: son haberden 1,5 sn sonra bak
                    h.removeCallbacks(check)
                    h.postDelayed(check, 1500)
                }
            }
            try {
                ctx.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, o)
                obs = o
            } catch (e: Exception) {
            }
        } else if (!want) stop()
    }

    fun stop() {
        val o = obs ?: return
        try {
            ctx.contentResolver.unregisterContentObserver(o)
        } catch (e: Exception) {
        }
        obs = null
        h.removeCallbacks(check)
    }

    private val check = Runnable {
        Thread {
            val s = Shots.latest(ctx) ?: return@Thread
            if (s.size <= 0) return@Thread // henüz yazılıyor: bitince yeniden haber gelir
            if (System.currentTimeMillis() / 1000 - s.addedSec > 60) return@Thread // yeni değil (silme vb. değişiklik)
            synchronized(ShotWatcher::class.java) {
                if (s.id == Prefs.lastShot(ctx)) return@Thread
                Prefs.setLastShot(ctx, s.id)
            }
            Sender.sendFiles(ctx, listOf(Outgoing(s.name, s.size, null, s.uri, s.uri)))
        }.start()
    }
}
