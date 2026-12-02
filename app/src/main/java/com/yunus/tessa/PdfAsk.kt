package com.yunus.tessa

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper

/** "PDF olarak mı, orijinal olarak mı?" sorusu. Paylaş menüsü ve uygulama içi gönder butonu ortak kullanır. */
object PdfAsk {
    private const val SECONDS = 15

    /** Soruyu gösterir; 15 sn cevap yoksa orijinal. [done] ana thread'de bir kez çağrılır (true = PDF). */
    fun ask(act: Activity, count: Int, done: (Boolean) -> Unit) {
        val h = Handler(Looper.getMainLooper())
        var answered = false
        var left = SECONDS
        val dlg = AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (count == 1) "Office dosyası" else "$count Office dosyası")
            .setMessage("PDF olarak mı, orijinal olarak mı gönderilsin?")
            .setPositiveButton("PDF", null)
            .setNegativeButton("Orijinal ($left)", null)
            .setCancelable(false)
            .create()
        fun answer(pdf: Boolean) {
            if (answered) return
            answered = true
            h.removeCallbacksAndMessages(null)
            try {
                if (dlg.isShowing) dlg.dismiss()
            } catch (e: Exception) {
                // etkinlik bu arada kapandıysa pencere zaten yok
            }
            done(pdf)
        }
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { answer(true) }
            dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { answer(false) }
        }
        dlg.show()
        h.postDelayed(object : Runnable {
            override fun run() {
                if (answered) return
                left--
                if (left <= 0) answer(false)
                else {
                    dlg.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = "Orijinal ($left)"
                    h.postDelayed(this, 1000)
                }
            }
        }, 1000)
    }
}
