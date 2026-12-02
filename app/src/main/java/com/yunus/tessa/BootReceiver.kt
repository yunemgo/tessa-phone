package com.yunus.tessa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Telefon yeniden başlayınca ve uygulama güncellenince bağlantıyı kendiliğinden başlatır
 * (kullanıcı uygulamayı kapatmadıysa). İkisi de Android 12+ arka plan başlatma kısıtından muaf.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val a = intent.action
        if (a != Intent.ACTION_BOOT_COMPLETED && a != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Prefs.token(context).isEmpty()) return
        // Kullanıcı "Uygulamayı kapat" dediyse, uygulamayı kendisi açana kadar başlatma
        if (Prefs.closed(context)) return
        try {
            context.startForegroundService(Intent(context, BridgeService::class.java))
        } catch (e: Exception) {
        }
    }
}
