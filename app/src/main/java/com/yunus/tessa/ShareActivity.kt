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

/**
 * Paylaş menüsünden "Tessa" seçilince dosyaları PC'ye yollar. Tessa kapalıysa kendisi açılır,
 * bağlanmayı bekler ("Bağlanıyor..."), sonra gönderir (ShareFlow). Office dosyası varsa önce "PDF mi, orijinal mi?" sorar.
 */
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
        if (uris.isEmpty() && text.isNullOrBlank()) {
            finish()
            return
        }

        // Bağlantı soru penceresi açıkken kurulmaya başlasın
        ShareFlow.ensureService(this)
        // Office dosyası varsa bir kez sor (PDF mi, orijinal mi); diğer dosyalar sormadan gider
        val office = uris.count { Net.isOffice(nameOf(this, it)) }
        if (office > 0) PdfAsk.ask(this, office) { pdf -> ShareFlow.start(this, uris, text, pdf) }
        else ShareFlow.start(this, uris, text, false)
    }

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
        /** Önbellek kopyalarının ön eki (24 saatten eski artıklar bu adla bulunur). */
        private const val PREFIX = "share_"
        /** Kopyalama sonrası telefonda en az bu kadar boş yer kalmalı; yoksa dosya kopyalanmadan gönderilir. */
        private const val SPACE_MARGIN = 200L * 1024 * 1024
        private const val OLD_MS = 24L * 60 * 60 * 1000

        /**
         * Uygulama içi "Dosya seç ve PC'ye gönder" butonu: uygulama açık ve bağlı olduğu için beklemeden gönderir.
         * [finish] ise etkinliği hazırlık bitince kapatır.
         */
        fun copyAndSend(act: Activity, uris: List<Uri>, text: String?, pdf: Boolean, finish: Boolean) {
            Toast.makeText(act, "PC'ye gönderiliyor...", Toast.LENGTH_SHORT).show()
            val app = act.applicationContext
            Thread {
                val items = prepare(app, uris, text)
                act.runOnUiThread {
                    Sender.viaService(act, items, pdf)
                    if (finish) act.finish()
                }
            }.start()
        }

        /** Önbellekte kalmış 24 saatten eski kopyaları siler (gönderim yarıda kaldıysa ya da uygulama kapandıysa). */
        fun cleanOld(ctx: Context) {
            val app = ctx.applicationContext
            Thread {
                try {
                    val limit = System.currentTimeMillis() - OLD_MS
                    app.cacheDir.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.startsWith(PREFIX) && f.lastModified() < limit) f.delete()
                    }
                } catch (e: Exception) {
                }
            }.start()
        }

        /** Paylaşılan dosyanın görünen adı; ad yoksa türünden uzantı tahmin edilir. */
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

        /**
         * Gönderilecek dosyaları hazırlar. Okuma izni paylaşım ekranı açıkken geçerli olduğu için dosyalar önbelleğe kopyalanır;
         * telefonda yeterli boş yer yoksa (ya da kopyalama yer yüzünden yarıda kalırsa) kopyalamadan doğrudan gönderilmek üzere işaretlenir.
         * Bu etkinlik açıkken (okuma izni varken) çağrılmalı. Arka planda çalıştır.
         */
        fun prepare(ctx: Context, uris: List<Uri>, text: String?): List<Outgoing> {
            val out = ArrayList<Outgoing>()
            for (u in uris) {
                try {
                    var name: String? = null
                    var size = -1L
                    ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            if (!c.isNull(0)) name = c.getString(0)
                            if (!c.isNull(1)) size = c.getLong(1)
                        }
                    }
                    if (name.isNullOrBlank()) {
                        val mime = ctx.contentResolver.getType(u)
                        val ext = if (mime != null) MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) else null
                        name = "dosya_" + System.currentTimeMillis() + (if (ext != null) ".$ext" else "")
                    }
                    val n = name!!
                    val free = try { ctx.cacheDir.usableSpace } catch (e: Exception) { 0L }
                    val fits = if (size >= 0) free > size + SPACE_MARGIN else free > SPACE_MARGIN
                    if (fits) {
                        when (val r = copy(ctx, u, n, size)) {
                            is CopyResult.Done -> { out.add(Outgoing(n, r.file.length(), r.file, null, u)); continue }
                            CopyResult.Cancelled -> continue
                            CopyResult.Failed -> {} // aşağıda doğrudan gönderilir
                        }
                    }
                    // Yer yok: kopyalamadan, paylaşılan dosyadan doğrudan gönder (PC boyutu bilmek ister)
                    val len = if (size >= 0) size else measure(ctx, u)
                    if (len >= 0) out.add(Outgoing(n, len, null, u, u))
                } catch (e: Exception) {
                }
            }
            if (uris.isEmpty() && !text.isNullOrBlank()) {
                try {
                    val f = File(ctx.cacheDir, PREFIX + System.nanoTime() + ".txt")
                    f.writeText(text)
                    out.add(Outgoing("Not_" + System.currentTimeMillis() + ".txt", f.length(), f, null))
                } catch (e: Exception) {
                }
            }
            return out
        }

        private sealed class CopyResult {
            class Done(val file: File) : CopyResult()
            object Cancelled : CopyResult()
            object Failed : CopyResult()
        }

        private fun copy(ctx: Context, u: Uri, name: String, size: Long): CopyResult {
            val tmp = File(ctx.cacheDir, PREFIX + System.nanoTime())
            val big = size >= Xfer.BIG
            if (big) Xfer.begin(ctx, true, name, size, true)
            try {
                var cancelled = false
                val input = ctx.contentResolver.openInputStream(u) ?: throw java.io.IOException("açılamadı")
                input.use { inp ->
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(65536)
                        var copied = 0L
                        while (true) {
                            if (big && Xfer.cancel) {
                                cancelled = true
                                break
                            }
                            val n = inp.read(buf)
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
                    return CopyResult.Cancelled
                }
                return CopyResult.Done(tmp)
            } catch (e: Exception) {
                // Çoğunlukla yer bitti: yarım kopyayı sil, kullanıcıya bir şey göstermeden doğrudan gönderilsin
                tmp.delete()
                if (big) Xfer.clear(ctx)
                return CopyResult.Failed
            }
        }

        /** Boyutu bildirilmeyen dosyayı bir kez okuyup boyutunu bulur; okunamazsa -1. */
        private fun measure(ctx: Context, u: Uri): Long {
            return try {
                ctx.contentResolver.openInputStream(u)?.use { inp ->
                    val buf = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        total += n
                    }
                    total
                } ?: -1L
            } catch (e: Exception) {
                -1L
            }
        }
    }
}
