package com.yunus.tessa

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * Bildirim durumu. Genel izin (Android 13 altı ve Huawei'nin kendi anahtarı dahil
 * areNotificationsEnabled'a yansır) ve Tessa'nın kanalları (kapalı / sessiz) kontrol edilir.
 */
object Notif {
    enum class Problem { NONE, APP_OFF, INCOMING_OFF, BRIDGE_OFF, INCOMING_SILENT }

    fun problem(ctx: Context): Problem {
        return try {
            Store.ensureChannels(ctx) // kanal henüz yoksa "kapalı" sanılmasın (var olanın ayarı değişmez)
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return Problem.APP_OFF
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val inc = nm.getNotificationChannel("incoming")?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
            val br = nm.getNotificationChannel("bridge")?.importance ?: NotificationManager.IMPORTANCE_MIN
            when {
                inc == NotificationManager.IMPORTANCE_NONE -> Problem.INCOMING_OFF
                br == NotificationManager.IMPORTANCE_NONE -> Problem.BRIDGE_OFF
                // "bridge" bilerek sessiz (MIN); "incoming" DEFAULT'un altındaysa ses/uyarı yok
                inc < NotificationManager.IMPORTANCE_DEFAULT -> Problem.INCOMING_SILENT
                else -> Problem.NONE
            }
        } catch (e: Exception) {
            Problem.NONE
        }
    }

    /** Gelen dosya bildirimi kullanıcıyı uyarabiliyor mu (kapalı ya da sessizse hayır). */
    fun incomingAlerts(ctx: Context): Boolean = when (problem(ctx)) {
        Problem.NONE, Problem.BRIDGE_OFF -> true
        else -> false
    }

    /** Sorunun ayar sayfasını açar: kanal sorunu varsa o kanalın sayfası, yoksa uygulamanın bildirim sayfası. */
    fun openSettings(a: Activity, p: Problem): Boolean {
        val pkg = a.packageName
        val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
        val channel = when (p) {
            Problem.INCOMING_OFF, Problem.INCOMING_SILENT -> "incoming"
            Problem.BRIDGE_OFF -> "bridge"
            else -> null
        }
        val list = ArrayList<Intent>()
        if (channel != null) {
            list.add(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, channel)
            )
        }
        list.add(app)
        list.add(info)
        list.add(Intent(Settings.ACTION_SETTINGS))
        return Background.open(a, list)
    }
}
