package com.yunus.tessa

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

/** Gelen dosyaları Galeri / İndirilenler'e kaydeder (izin gerekmez: MediaStore). */
object Store {
    private val nid = AtomicInteger(100)

    /** [videoToMovies] false: video da İndirilenler/Tessa'ya (dönüştürme sonuçları: resimler Resimler/Tessa, gerisi İndirilenler/Tessa). */
    fun save(ctx: Context, name: String, mime: String, input: InputStream, videoToMovies: Boolean = true): Uri? {
        val isImage = mime.startsWith("image/")
        val isVideo = videoToMovies && mime.startsWith("video/")
        val values = ContentValues()
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime)
        values.put(
            MediaStore.MediaColumns.RELATIVE_PATH,
            if (isImage) "Pictures/Tessa" else if (isVideo) "Movies/Tessa" else "Download/Tessa"
        )
        values.put(MediaStore.MediaColumns.IS_PENDING, 1)

        val collection: Uri = when {
            isImage -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            isVideo -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(collection, values) ?: return null
        try {
            val out = resolver.openOutputStream(uri) ?: throw java.io.IOException("açılamadı")
            out.use { input.copyTo(it, 65536) }
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (x: Exception) {
            }
            throw e
        }
        val done = ContentValues()
        done.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, done, null, null)
        return uri
    }

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("bridge", "Bağlantı", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel("transfer", "Aktarım ilerlemesi", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("incoming", "Gelen dosyalar", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun notifyReceived(ctx: Context, name: String, mime: String, uri: Uri?, title: String = "PC'den geldi") {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val b = Notification.Builder(ctx, "incoming")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(name)
                .setAutoCancel(true)
            if (uri != null) {
                val view = Intent(Intent.ACTION_VIEW)
                view.setDataAndType(uri, mime)
                view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                b.setContentIntent(PendingIntent.getActivity(ctx, nid.get(), view, PendingIntent.FLAG_IMMUTABLE))
            }
            nm.notify(nid.incrementAndGet(), b.build())
        } catch (e: Exception) {
        }
    }
}
