package com.yunus.tessa

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.File

/** Paylaş menüsünden "Tessa" seçilince dosyaları PC'ye yollar. Office dosyası varsa sadece "PDF mi, orijinal mi?" sorusunu gösterir. */
class ShareActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Prefs.token(this).isEmpty()) {
            Toast.makeText(this, "Önce Tessa'yı açıp PC ile eşleştir", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        val uris = ArrayList<Uri>()
        if (intent.action == Intent.ACTION_SEND) {
            val u = streamExtra()
            if (u != null) uris.add(u)
        } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            uris.addAll(streamListExtra())
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)

        // Office dosyası varsa bir kez sor (PDF mi, orijinal mi); diğer dosyalar sormadan gider
        val office = uris.count { Net.isOffice(nameOf(this, it)) }
        if (office > 0) PdfAsk.ask(this, office) { pdf -> send(uris, text, pdf) }
        else send(uris, text, false)
    }

    private fun send(uris: List<Uri>, text: String?, pdf: Boolean) = copyAndSend(this, uris, text, pdf, true)

    @Suppress("DEPRECATION")
    private fun streamExtra(): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamListExtra(): List<Uri> {
        val l: ArrayList<Uri>? =
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        return l ?: emptyList()
    }

    companion object {
        /**
         * Ortak gönderme akışı (Paylaş menüsü, uygulama içi buton, bildirimdeki "Dosya gönder"):
         * dosyaları önce önbelleğe kopyalar (okuma izni etkinlik açıkken geçerli), [finish] ise etkinliği kapatır,
         * sonra Sender.sendFiles ile PC'ye yollar (100 MB üstünde ilerleme bildirimi dahil).
         */
        fun copyAndSend(act: Activity, uris: List<Uri>, text: String?, pdf: Boolean, finish: Boolean) {
            Toast.makeText(act, "PC'ye gönderiliyor...", Toast.LENGTH_SHORT).show()
            val app = act.applicationContext
            Thread {
                val files = copyUris(app, uris).toMutableList()
                if (uris.isEmpty() && !text.isNullOrBlank()) {
                    val f = File(app.cacheDir, "share_" + System.nanoTime() + ".txt")
                    f.writeText(text)
                    files.add(Pair("Not_" + System.currentTimeMillis() + ".txt", f))
                }
                if (finish) act.runOnUiThread { act.finish() }
                if (files.isNotEmpty()) Sender.sendFiles(app, files, pdf)
            }.start()
        }

        /** Paylaşılan dosyanın görünen adı; ad yoksa türünden uzantı tahmin edilir (copyUris ile aynı mantık). */
        fun nameOf(ctx: Context, u: Uri): String {
            try {
                ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) {
                        val n = c.getString(0)
                        if (!n.isNullOrBlank()) return n
                    }
                }
            } catch (e: Exception) {
            }
            val mime = try { ctx.contentResolver.getType(u) } catch (e: Exception) { null }
            val ext = if (mime != null) MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) else null
            return if (ext != null) "dosya.$ext" else "dosya"
        }

        /** URI'leri önbelleğe kopyalar, (görünen ad, dosya) listesi döner. */
        fun copyUris(ctx: Context, uris: List<Uri>): List<Pair<String, File>> {
            val out = ArrayList<Pair<String, File>>()
            for (u in uris) {
                try {
                    var name: String? = null
                    var size = -1L
                    ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            name = c.getString(0)
                            if (!c.isNull(1)) size = c.getLong(1)
                        }
                    }
                    if (name.isNullOrBlank()) {
                        val mime = ctx.contentResolver.getType(u)
                        val ext = if (mime != null) MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) else null
                        name = "dosya_" + System.currentTimeMillis() + (if (ext != null) ".$ext" else "")
                    }
                    val tmp = File(ctx.cacheDir, "share_" + System.nanoTime())
                    val big = size >= Xfer.BIG
                    if (big) Xfer.begin(ctx, true, name!!, size, true)
                    var cancelled = false
                    ctx.contentResolver.openInputStream(u)?.use { input ->
                        tmp.outputStream().use { o ->
                            val buf = ByteArray(65536)
                            var copied = 0L
                            while (true) {
                                if (big && Xfer.cancel) {
                                    cancelled = true
                                    break
                                }
                                val n = input.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                                copied += n
                                if (big) Xfer.update(ctx, copied)
                            }
                        }
                    }
                    if (cancelled) {
                        tmp.delete()
                        Xfer.finish(ctx, false, "İptal edildi")
                        continue
                    }
                    if (tmp.exists()) out.add(Pair(name!!, tmp))
                } catch (e: Exception) {
                    if (Xfer.state == 1 && Xfer.preparing) Xfer.finish(ctx, false, "Hazırlanamadı")
                }
            }
            return out
        }
    }
}
