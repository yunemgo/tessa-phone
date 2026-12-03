package com.yunus.tessa

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * Paylaş menüsü ve bildirimdeki "Dosya gönder" için ortak akış:
 * Tessa kapalıysa açar, en fazla 10 sn bağlantıyı bekler ("Bağlanıyor..."), bağlanınca gönderir.
 * Bağlanamazsa "PC bulunamadı" der; dosyalar önbellekte durur, "Tekrar dene" ile yeniden denenir.
 */
object ShareFlow {
    private const val WAIT_MS = 10_000L

    /** Servis çalışmıyorsa ya da kullanıcı kapatmışsa başlatır: paylaşmak "Tessa'yı kullanıyorum" demek. */
    fun ensureService(ctx: Context) {
        if (State.running && !Prefs.closed(ctx)) return
        Prefs.setClosed(ctx, false)
        try {
            ctx.startForegroundService(Intent(ctx, BridgeService::class.java))
        } catch (e: Exception) {
        }
    }

    /** [act] açık kaldığı sürece paylaşılan dosyaları okuyabiliriz; akış bitince etkinliği kapatır. */
    fun start(act: Activity, uris: List<Uri>, text: String?, pdf: Boolean) {
        ShareActivity.cleanOld(act)
        Flow(act, uris, text, pdf).begin()
    }

    private class Flow(val act: Activity, val uris: List<Uri>, val text: String?, val pdf: Boolean) {
        private val h = Handler(Looper.getMainLooper())
        private val lock = Any()
        private var items: List<Outgoing>? = null   // hazırlık bitince dolar
        @Volatile private var over = false           // gönderildi ya da vazgeçildi
        private var deadline = 0L
        private lateinit var dlg: AlertDialog
        private lateinit var msg: TextView
        private lateinit var spin: ProgressBar

        /** Sadece metin paylaşıldı: dosya hazırlanmaz, metin PC panosuna gider. */
        private val textOnly: String? = if (uris.isEmpty() && !text.isNullOrBlank()) text else null

        fun begin() {
            val app = act.applicationContext
            if (textOnly != null) {
                items = emptyList()
                buildDialog()
                attempt()
                return
            }
            Thread {
                val r = ShareActivity.prepare(app, uris, text)
                synchronized(lock) {
                    if (over) r.forEach { it.cleanup() } else items = r
                }
            }.start()
            buildDialog()
            attempt()
        }

        private fun buildDialog() {
            val b = AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            val c = b.context
            val d = c.resources.displayMetrics.density
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            val p = (24 * d).toInt()
            row.setPadding(p, p, p, (8 * d).toInt())
            spin = ProgressBar(c)
            spin.isIndeterminate = true
            spin.layoutParams = LinearLayout.LayoutParams((32 * d).toInt(), (32 * d).toInt()).also { it.rightMargin = (16 * d).toInt() }
            msg = TextView(c)
            msg.textSize = 16f
            row.addView(spin)
            row.addView(msg)
            dlg = b.setView(row)
                .setPositiveButton("Tekrar dene", null)
                .setNegativeButton("Vazgeç", null)
                .create()
            dlg.setCanceledOnTouchOutside(false)
            dlg.setOnCancelListener { cancel() } // geri tuşu = vazgeç
            dlg.setOnShowListener {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { attempt() }
                dlg.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { cancel() }
                dlg.getButton(AlertDialog.BUTTON_POSITIVE).visibility = View.GONE
            }
            dlg.show()
        }

        /** Bağlantıyı (yeniden) dener: en fazla WAIT_MS bekler. */
        private fun attempt() {
            ensureService(act)
            deadline = System.currentTimeMillis() + WAIT_MS
            msg.text = "Bağlanıyor..."
            spin.visibility = View.VISIBLE
            dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.visibility = View.GONE
            h.removeCallbacks(tick)
            h.post(tick)
        }

        private val tick = object : Runnable {
            override fun run() {
                if (over) return
                if (act.isDestroyed) {
                    cancel()
                    return
                }
                val ready = synchronized(lock) { items }
                when {
                    State.online -> {
                        if (ready != null) {
                            send(ready)
                            return
                        }
                        msg.text = "Hazırlanıyor..." // bağlandı, büyük dosya hâlâ kopyalanıyor
                    }
                    State.status.startsWith("Eşleşme geçersiz") -> {
                        fail("Eşleşme geçersiz. Tessa'yı açıp PC ile yeniden eşleştir.")
                        return
                    }
                    System.currentTimeMillis() > deadline -> {
                        fail("PC bulunamadı, aynı ağda mısın?")
                        return
                    }
                }
                h.postDelayed(this, 250)
            }
        }

        private fun fail(text: String) {
            msg.text = text
            spin.visibility = View.GONE
            dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.visibility = View.VISIBLE
        }

        private fun send(ready: List<Outgoing>) {
            over = true
            close()
            val t = textOnly
            if (t != null) {
                Toast.makeText(act, "Metin PC'ye gönderiliyor...", Toast.LENGTH_SHORT).show()
                Sender.sendText(act, t)
            } else if (ready.isEmpty()) {
                Toast.makeText(act, "Dosya okunamadı", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(act, "PC'ye gönderiliyor...", Toast.LENGTH_SHORT).show()
                Sender.viaService(act, ready, pdf)
            }
            act.finish()
        }

        private fun cancel() {
            synchronized(lock) {
                over = true
                items?.forEach { it.cleanup() } // hazırlık sürüyorsa bitince temizlenir
                items = null
            }
            h.removeCallbacks(tick)
            close()
            if (!act.isFinishing) act.finish()
        }

        private fun close() {
            try {
                if (dlg.isShowing) dlg.dismiss()
            } catch (e: Exception) {
            }
        }
    }
}
