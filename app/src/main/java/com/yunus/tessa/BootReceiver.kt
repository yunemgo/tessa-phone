package com.yunus.tessa

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Telefon yeniden başlayınca bağlantıyı kendiliğinden başlatır (kullanıcı uygulamayı kapatmadıysa). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.token(context).isEmpty()) return
        // Kullanıcı "Uygulamayı kapat" dediyse, uygulamayı kendisi açana kadar başlatma
        if (Prefs.closed(context)) return
        try {
            context.startForegroundService(Intent(context, BridgeService::class.java))
        } catch (e: Exception) {
        }
    }
}
