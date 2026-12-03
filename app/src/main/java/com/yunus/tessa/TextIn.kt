package com.yunus.tessa

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast

/** PC'den gelen metin: "Metin geldi" bildirimi (önizleme, Kopyala, bağlantıysa Aç) ve panoya kopyalama. */
object TextIn {
    const val ACTION_COPY = "com.yunus.tessa.COPY_TEXT"
    private val urlRx = Regex("(https?://|www\\.)[^\\s]+", RegexOption.IGNORE_CASE)

    /** Metindeki ilk bağlantı (yoksa null). */
    fun link(text: String): String? {
        val m = urlRx.find(text) ?: return null
        val u = m.value.trimEnd('.', ',', ';', ')', ']', '"', '\'')
        return if (u.startsWith("www.", true)) "https://$u" else u
    }

    fun copy(ctx: Context, text: String) {
        try {
            val cm = ctx.getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("Tessa", text))
            // Android 13+ kopyalanınca kendisi haber veriyor
            if (Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "Kopyalandı", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(ctx, "Kopyalanamadı", Toast.LENGTH_SHORT).show()
        }
    }

    fun notify(ctx: Context, entryId: Long, text: String) {
        try {
            Store.ensureChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val nid = 1000 + (entryId % 100000).toInt()
            val copy = PendingIntent.getBroadcast(
                ctx, nid,
                Intent(ctx, TextReceiver::class.java).setAction(ACTION_COPY).putExtra("id", entryId).putExtra("nid", nid),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val open = PendingIntent.getActivity(
                ctx, nid,
                Intent(ctx, MainActivity::class.java).putExtra("tab", "history")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val preview = if (text.length > 1000) text.take(1000) + "…" else text
            val first = preview.lineSequence().firstOrNull { it.isNotBlank() } ?: preview
            val b = Notification.Builder(ctx, "incoming")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("Metin geldi")
                .setContentText(first.take(200))
                .setStyle(Notification.BigTextStyle().bigText(preview))
                .setAutoCancel(true)
                .setContentIntent(open)
                .addAction(0, "Kopyala", copy)
            val url = link(text)
            if (url != null) {
                val view = PendingIntent.getActivity(
                    ctx, nid + 1,
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                b.addAction(0, "Aç", view)
            }
            nm.notify(nid, b.build())
        } catch (e: Exception) {
        }
    }
}

/** Bildirimdeki "Kopyala": metni geçmişten alıp panoya koyar, bildirimi kapatır. */
class TextReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != TextIn.ACTION_COPY) return
        val e = History.get(ctx, i.getLongExtra("id", -1L))
        val t = e?.text
        if (t != null) TextIn.copy(ctx, t)
        try {
            (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(i.getIntExtra("nid", 0))
        } catch (x: Exception) {
        }
    }
}
