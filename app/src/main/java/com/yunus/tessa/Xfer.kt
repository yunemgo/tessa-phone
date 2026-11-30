package com.yunus.tessa

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.io.FilterInputStream
import java.io.InputStream
import java.util.Locale

/**
 * 100 MB ve üstü aktarımların ilerleme durumu. Uygulama ekranı ve bildirim buradan beslenir.
 * Küçük dosyalarda hiç kullanılmaz (hiçbir şey görünmez).
 */
object Xfer {
    const val BIG = 100L * 1024 * 1024
    const val NOTIF_ID = 2

    @Volatile var state = 0          // 0 yok, 1 sürüyor, 2 bitti, 3 kesildi/iptal
    @Volatile var up = true          // true: telefondan PC'ye
    @Volatile var preparing = false  // gönderilmeden önce kopyalanıyor
    @Volatile var name = ""
    @Volatile var total = 0L
    @Volatile var done = 0L
    @Volatile var startMs = 0L
    @Volatile var cancel = false
    @Volatile var msg = ""
    private var lastNotif = 0L

    fun begin(ctx: Context, up: Boolean, name: String, total: Long, preparing: Boolean = false) {
        Store.ensureChannels(ctx)
        this.up = up
        this.name = name
        this.total = total
        this.done = 0L
        this.preparing = preparing
        this.cancel = false
        this.msg = ""
        this.startMs = System.currentTimeMillis()
        this.state = 1
        lastNotif = 0L
        notifyProgress(ctx)
    }

    fun update(ctx: Context, d: Long) {
        done = d
        val now = System.currentTimeMillis()
        if (now - lastNotif > 700) {
            lastNotif = now
            notifyProgress(ctx)
        }
    }

    fun finish(ctx: Context, ok: Boolean, message: String) {
        if (ok) done = total
        msg = message
        state = if (ok) 2 else 3
        preparing = false
        notifyDone(ctx)
    }

    fun clear(ctx: Context) {
        state = 0
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
        } catch (e: Exception) {
        }
    }

    fun fraction(): Float = if (total > 0) Math.min(1f, done.toFloat() / total.toFloat()) else 0f

    fun title(): String = when (state) {
        1 -> if (preparing) "Hazırlanıyor" else if (up) "PC'ye gönderiliyor" else "PC'den alınıyor"
        2 -> if (up) "Gönderim tamamlandı" else "Alım tamamlandı"
        3 -> if (msg.isEmpty()) "Kesildi" else msg
        else -> ""
    }

    private fun fmtSize(b: Long): String =
        if (b >= 1073741824L) String.format(Locale.US, "%.1f GB", b / 1073741824.0)
        else String.format(Locale.US, "%d MB", b / 1048576L)

    private fun fmtTime(sec: Long): String {
        if (sec < 60) return "$sec sn"
        if (sec < 3600) return "${sec / 60} dk ${sec % 60} sn"
        return "${sec / 3600} sa ${(sec % 3600) / 60} dk"
    }

    /** "42% · 1,3 GB / 3,0 GB · 12,3 MB/sn · 3 dk 10 sn" */
    fun info(): String {
        val pct = (fraction() * 100).toInt()
        val sb = StringBuilder()
        sb.append(pct).append("% · ").append(fmtSize(done)).append(" / ").append(fmtSize(total))
        val secs = (System.currentTimeMillis() - startMs) / 1000.0
        if (secs > 1.0 && done > 0) {
            val speed = done / secs
            sb.append(" · ").append(String.format(Locale.US, "%.1f MB/sn", speed / 1048576.0))
            val left = ((total - done) / speed).toLong()
            sb.append(" · ").append(fmtTime(left))
        }
        return sb.toString()
    }

    private fun svc(ctx: Context, code: Int, action: String): PendingIntent =
        PendingIntent.getService(
            ctx, code, Intent(ctx, BridgeService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE
        )

    private fun notifyProgress(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            @Suppress("DEPRECATION")
            val b = Notification.Builder(ctx, "transfer")
                .setSmallIcon(if (up) android.R.drawable.stat_sys_upload else android.R.drawable.stat_sys_download)
                .setContentTitle(title())
                .setContentText(name + " · " + info())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(1000, (fraction() * 1000).toInt(), false)
                .setContentIntent(open)
                .addAction(0, "İptal", svc(ctx, 2, BridgeService.ACTION_CANCEL))
            nm.notify(NOTIF_ID, b.build())
        } catch (e: Exception) {
        }
    }

    private fun notifyDone(ctx: Context) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            @Suppress("DEPRECATION")
            val b = Notification.Builder(ctx, "transfer")
                .setSmallIcon(if (state == 2) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
                .setContentTitle(title())
                .setContentText(name)
                .setOngoing(false)
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, "Kapat", svc(ctx, 3, BridgeService.ACTION_DISMISS))
            nm.notify(NOTIF_ID, b.build())
        } catch (e: Exception) {
        }
    }
}

/** Alınan dosyayı okurken ilerlemeyi bildirir; iptal istenirse okumayı keser. */
class CountingInput(private val ctx: Context, input: InputStream) : FilterInputStream(input) {
    private var n = 0L

    private fun guard() {
        if (Xfer.cancel) throw Net.CancelledException()
    }

    override fun read(): Int {
        guard()
        val r = super.read()
        if (r >= 0) {
            n++
            Xfer.update(ctx, n)
        }
        return r
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        guard()
        val r = super.read(b, off, len)
        if (r > 0) {
            n += r
            Xfer.update(ctx, n)
        }
        return r
    }
}
