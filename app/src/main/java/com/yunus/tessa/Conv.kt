package com.yunus.tessa

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dönüştürme. Telefonda yapılanlar (resim biçimleri, küçültme, resimlerden PDF, PDF'ten resim) burada;
 * diğerleri PC'ye gider (Tessa Win v30+: POST /convert, sonuç poll ile conv = iş kimliği olarak gelir, BridgeService kaydeder).
 * Sonuçlar İndirilenler/Tessa'ya (resimler Resimler/Tessa'ya) kaydedilir ve Geçmiş'te "Dönüştürüldü" olarak görünür.
 */
object Conv {
    enum class Kind { OTHER, WORD, EXCEL, CSV, PPT, PDF, IMAGE, VIDEO, AUDIO }

    class Target(val id: String, val label: String, val local: Boolean, val multi: Boolean, val kinds: Set<Kind>, val minFiles: Int = 1)

    private val IMG = setOf(Kind.IMAGE)
    private val PDF1 = setOf(Kind.PDF)

    /** Kimlikler PC'dekilerle aynı (Converter.Targets); "webp" sadece telefonda. */
    val TARGETS = listOf(
        Target("jpg", "JPG", true, false, IMG),
        Target("png", "PNG", true, false, IMG),
        Target("webp", "WEBP", true, false, IMG),
        Target("resize", "Küçült / sıkıştır", true, false, IMG),
        Target("imgpdf", "Tek PDF", true, true, IMG),
        Target("pdfimg", "Resim (her sayfa)", true, false, PDF1),
        Target("pdf", "PDF", false, false, setOf(Kind.WORD, Kind.EXCEL, Kind.PPT)),
        Target("txt", "Düz metin (TXT)", false, false, setOf(Kind.WORD)),
        Target("csv", "CSV", false, false, setOf(Kind.EXCEL)),
        Target("xlsx", "Excel (XLSX)", false, false, setOf(Kind.CSV)),
        Target("docx", "Word (DOCX)", false, false, PDF1),
        Target("merge", "Birleştir", false, true, PDF1, 2),
        Target("split", "Sayfalara böl", false, false, PDF1),
        Target("range", "Sayfa aralığı", false, false, PDF1),
        Target("mp3", "MP3", false, false, setOf(Kind.VIDEO, Kind.AUDIO)),
        Target("m4a", "M4A", false, false, setOf(Kind.VIDEO, Kind.AUDIO)),
        Target("wav", "WAV", false, false, setOf(Kind.AUDIO)),
        Target("v720", "720p'ye küçült", false, false, setOf(Kind.VIDEO)),
        Target("v480", "480p'ye küçült", false, false, setOf(Kind.VIDEO)),
    )

    fun find(id: String?): Target? = TARGETS.firstOrNull { it.id == id }

    fun kindOf(name: String): Kind = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "doc", "docx", "rtf", "odt" -> Kind.WORD
        "xls", "xlsx", "xlsm", "ods" -> Kind.EXCEL
        "csv" -> Kind.CSV
        "ppt", "pptx", "odp" -> Kind.PPT
        "pdf" -> Kind.PDF
        "png", "jpg", "jpeg", "bmp", "webp", "gif", "heic", "heif" -> Kind.IMAGE
        "mp4", "mov", "m4v", "mkv", "avi", "wmv", "3gp", "webm" -> Kind.VIDEO
        "mp3", "m4a", "wav", "wma", "aac", "flac", "ogg", "opus" -> Kind.AUDIO
        else -> Kind.OTHER
    }

    fun kindLabel(k: Kind): String = when (k) {
        Kind.WORD -> "Word belgesi"
        Kind.EXCEL -> "Excel tablosu"
        Kind.CSV -> "CSV tablosu"
        Kind.PPT -> "PowerPoint sunusu"
        Kind.PDF -> "PDF"
        Kind.IMAGE -> "Resim"
        Kind.VIDEO -> "Video"
        Kind.AUDIO -> "Ses"
        Kind.OTHER -> "Desteklenmeyen tür"
    }

    /** Seçenekler (PC'ye sorgu parametresi olarak da gider). */
    class Opts {
        var fmt = "png"        // PDF -> resim
        var dpi = 150
        var quality = 85
        var resize = "none"    // none | pct | px
        var value = 100
        var pages = ""
        var all = false        // Excel -> CSV: tüm sayfalar
        fun query(): Map<String, String> = mapOf(
            "fmt" to fmt, "dpi" to dpi.toString(), "q" to quality.toString(), "resize" to resize,
            "val" to value.toString(), "pages" to pages, "all" to if (all) "1" else "0"
        )
    }

    // ---------------- İşler ----------------

    class Result(val name: String, val mime: String, val uri: Uri)

    class Job(val id: String, val label: String, val names: List<String>, val remote: Boolean) {
        @Volatile var state = 0            // 0 sürüyor, 1 bitti, 2 hata/iptal
        @Volatile var stage = ""
        @Volatile var progress = -1.0      // 0..1, -1 belirsiz
        @Volatile var error: String? = null
        @Volatile var expect = 0           // PC'den gelecek sonuç sayısı (ilk sonuçla öğrenilir)
        @Volatile var cancel = false
        @Volatile var waitSince = 0L       // PC'nin sonucu beklenmeye başlandığı an
        val results = CopyOnWriteArrayList<Result>()
    }

    /** En yeni en başta. Uygulama kapanınca sıfırlanır (sonuçlar Geçmiş'te kalır). */
    val jobs = CopyOnWriteArrayList<Job>()
    @Volatile var version = 0
    private fun bump() { version++ }

    /** PC'nin sonucu bu kadar sürede gelmezse "yanıt gelmedi" (PC 1 saat saklar). */
    private const val REMOTE_WAIT_MS = 65L * 60 * 1000

    fun checkTimeouts() {
        val now = System.currentTimeMillis()
        for (j in jobs) if (j.remote && j.state == 0 && j.waitSince > 0 && now - j.waitSince > REMOTE_WAIT_MS) fail(j, "PC'den sonuç gelmedi")
    }

    private fun fail(j: Job, msg: String) {
        j.error = msg
        j.state = 2
        bump()
    }

    fun cancel(j: Job) {
        j.cancel = true
        if (j.state == 0) fail(j, "İptal edildi")
    }

    fun isCanceled(id: String): Boolean = jobs.firstOrNull { it.id == id }?.cancel == true

    // ---------------- PC'nin yapabildikleri ----------------

    @Volatile var caps: Net.Caps? = null
    @Volatile var capsOld = false          // PC dönüştürmeyi bilmiyor (eski Tessa Win)
    @Volatile var capsAt = 0L
    @Volatile private var capsBusy = false

    /** /caps'i arka planda yeniler (en fazla 30 sn'de bir; force ile hemen). */
    fun refreshCaps(ctx: Context, force: Boolean = false) {
        if (capsBusy || (!force && System.currentTimeMillis() - capsAt < 30000)) return
        if (Prefs.token(ctx).isEmpty()) return
        capsBusy = true
        val app = ctx.applicationContext
        Thread {
            try {
                val host = Net.resolveHost(app)
                if (host != null) {
                    try {
                        caps = Net.caps(host, Prefs.token(app))
                        capsOld = false
                    } catch (e: Net.OldPcException) {
                        caps = null
                        capsOld = true
                    }
                    capsAt = System.currentTimeMillis()
                }
            } catch (e: Exception) {
            } finally {
                capsBusy = false
                bump()
            }
        }.start()
    }

    /** PC hedefi şu an neden kullanılamıyor; kullanılabiliyorsa null. */
    fun pcReason(t: Target): String? {
        if (t.local) return null
        if (!State.online) return "PC gerekli (bağlı değil)"
        if (capsOld) return "PC'deki Tessa'yı güncelle"
        val c = caps ?: return "PC'ye soruluyor..."
        if (!c.targets.contains(t.id)) return if (t.id in setOf("pdf", "txt", "csv", "xlsx", "docx")) "PC'de Microsoft Office gerekli" else "PC'de yapılamıyor"
        return null
    }

    // ---------------- Başlatma ----------------

    fun nameOf(ctx: Context, u: Uri): String = ShareActivity.nameOf(ctx, u)

    fun sizeOf(ctx: Context, u: Uri): Long {
        try {
            ctx.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) {
                    val s = c.getLong(0)
                    if (s >= 0) return s
                }
            }
        } catch (e: Exception) {
        }
        // Boyut bilinmiyor: bir kez okuyup say (PC Content-Length ister)
        return try {
            var n = 0L
            ctx.contentResolver.openInputStream(u)?.use { inp ->
                val buf = ByteArray(65536)
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    n += r
                }
            }
            n
        } catch (e: Exception) {
            -1L
        }
    }

    fun start(ctx: Context, t: Target, uris: List<Uri>, names: List<String>, o: Opts): Job {
        val label = if (t.multi) "${uris.size} dosya → ${t.label}" else if (uris.size == 1) names[0] + " → " + t.label else "${uris.size} dosya → ${t.label}"
        val j = Job(UUID.randomUUID().toString().replace("-", ""), label, names, !t.local)
        j.stage = "Başlıyor..."
        jobs.add(0, j)
        while (jobs.size > 20) jobs.removeAt(jobs.size - 1)
        bump()
        val app = ctx.applicationContext
        Thread {
            try {
                if (t.local) runLocal(app, j, t, uris, names, o) else runRemote(app, j, t, uris, names, o)
            } catch (e: Net.CancelledException) {
                fail(j, "İptal edildi")
            } catch (e: Net.OldPcException) {
                capsOld = true
                fail(j, "PC'deki Tessa dönüştürmeyi bilmiyor. PC'de Ayarlar > Güncelle'ye bas.")
            } catch (e: OutOfMemoryError) {
                fail(j, "Dosya telefon için çok büyük")
            } catch (e: Exception) {
                fail(j, e.message ?: e.toString())
            }
        }.start()
        return j
    }

    // ---------------- PC'de ----------------

    private fun runRemote(app: Context, j: Job, t: Target, uris: List<Uri>, names: List<String>, o: Opts) {
        val max = caps?.max ?: (2L * 1024 * 1024 * 1024)
        j.stage = "Hazırlanıyor..."
        bump()
        val sizes = uris.map { sizeOf(app, it) }
        for ((i, s) in sizes.withIndex()) {
            if (s < 0) throw IOException("Dosya okunamadı: " + names[i])
            if (s > max) throw IOException("Dosya çok büyük (en fazla 2 GB): " + names[i])
        }
        val host = Net.resolveHost(app) ?: throw IOException("PC'ye ulaşılamadı. Tessa Win açık mı, aynı ağda mısınız?")
        val token = Prefs.token(app)
        val n = uris.size
        var lastBump = 0L
        for (i in 0 until n) {
            if (j.cancel) throw Net.CancelledException()
            j.stage = if (n == 1) "PC'ye gönderiliyor" else "PC'ye gönderiliyor ${i + 1}/$n"
            j.progress = 0.0
            bump()
            val size = sizes[i]
            Net.convert(host, token, j.id, i, n, names[i], t.id, o.query(), size,
                { app.contentResolver.openInputStream(uris[i]) ?: throw IOException("Dosya okunamadı: " + names[i]) }) { sent ->
                if (j.cancel) throw Net.CancelledException()
                j.progress = if (size > 0) sent.toDouble() / size else -1.0
                val now = System.currentTimeMillis()
                if (now - lastBump > 300) { lastBump = now; bump() }
            }
        }
        j.stage = "PC dönüştürüyor..."
        j.progress = -1.0
        j.waitSince = System.currentTimeMillis()
        bump()
    }

    /** BridgeService: PC'den bu işin bir sonucu geldi ve kaydedildi. */
    fun onRemoteResult(id: String, name: String, mime: String, uri: Uri, cn: Int) {
        val j = jobs.firstOrNull { it.id == id } ?: return
        j.results.add(Result(name, mime, uri))
        if (cn > 0) j.expect = cn
        j.stage = if (j.expect > 1) "Geliyor ${j.results.size}/${j.expect}" else "Geldi"
        if (j.results.size >= max(1, j.expect)) {
            j.state = 1
            j.stage = "Bitti"
        }
        bump()
    }

    fun onRemoteError(id: String, err: String) {
        val j = jobs.firstOrNull { it.id == id } ?: return
        fail(j, err)
    }

    // ---------------- Telefonda ----------------

    private fun stem(name: String): String = name.substringBeforeLast('.').ifEmpty { name }

    private fun runLocal(app: Context, j: Job, t: Target, uris: List<Uri>, names: List<String>, o: Opts) {
        when (t.id) {
            "imgpdf" -> {
                j.stage = "PDF hazırlanıyor"
                bump()
                val f = imagesToPdf(app, j, uris, names)
                save(app, j, stem(names[0]) + "_donusturuldu.pdf", "application/pdf", f)
            }
            "pdfimg" -> for ((i, u) in uris.withIndex()) pdfToImages(app, j, u, names[i], o)
            else -> for ((i, u) in uris.withIndex()) {
                if (j.cancel) throw Net.CancelledException()
                j.stage = if (uris.size == 1) "Dönüştürülüyor" else "Dönüştürülüyor ${i + 1}/${uris.size}"
                j.progress = i.toDouble() / uris.size
                bump()
                val fmt = if (t.id == "resize") sameFormat(names[i]) else t.id
                val bmp = decode(app, u, o.resize, o.value, 8000)
                val f = tmp(app, fmt)
                try {
                    f.outputStream().use { encode(bmp, fmt, o.quality, it) }
                } finally {
                    bmp.recycle()
                }
                save(app, j, stem(names[i]) + "_donusturuldu." + fmt, mimeOfFmt(fmt), f)
            }
        }
        j.state = 1
        j.stage = "Bitti"
        j.progress = 1.0
        bump()
    }

    private fun sameFormat(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "png" -> "png"
        "webp" -> "webp"
        else -> "jpg"
    }

    private fun mimeOfFmt(fmt: String) = when (fmt) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "image/jpeg"
    }

    private fun tmp(app: Context, ext: String): File = File(app.cacheDir, "conv_" + System.nanoTime() + "." + ext)

    /** Kaydeder (Resimler/Tessa ya da İndirilenler/Tessa), Geçmiş'e yazar, geçici dosyayı siler. */
    private fun save(app: Context, j: Job, name: String, mime: String, f: File) {
        try {
            val size = f.length()
            val uri = f.inputStream().use { Store.save(app, name, mime, it, videoToMovies = false) } ?: throw IOException("Kaydedilemedi")
            try {
                History.add(app, true, name, mime, size, uri.toString(), null, conv = true)
            } catch (e: Exception) {
            }
            j.results.add(Result(name, mime, uri))
            bump()
        } finally {
            f.delete()
        }
    }

    /** EXIF yönü kendiliğinden uygulanır (ImageDecoder). HEIC de açılır (Android 10+). */
    private fun decode(app: Context, u: Uri, resize: String, value: Int, maxLong: Int): Bitmap {
        val src = ImageDecoder.createSource(app.contentResolver, u)
        return try {
            ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                val long = max(w, h).coerceAtLeast(1)
                var s = when (resize) {
                    "pct" -> value.coerceIn(1, 100) / 100.0
                    "px" -> (value.toDouble() / long).coerceAtMost(1.0)
                    else -> 1.0
                }
                if (long * s > maxLong) s = maxLong.toDouble() / long
                if (s < 0.999) dec.setTargetSize(max(1, (w * s).roundToInt()), max(1, (h * s).roundToInt()))
            }
        } catch (e: ImageDecoder.DecodeException) {
            throw IOException("Resim açılamadı (biçim desteklenmiyor ya da dosya bozuk)")
        }
    }

    private fun encode(bmp: Bitmap, fmt: String, quality: Int, out: OutputStream) {
        val b = if (fmt == "jpg" && bmp.hasAlpha()) flatten(bmp) else bmp
        try {
            @Suppress("DEPRECATION")
            val cf = when (fmt) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                else -> Bitmap.CompressFormat.JPEG
            }
            if (!b.compress(cf, if (fmt == "png") 100 else quality.coerceIn(10, 100), out)) throw IOException("Kaydedilemedi")
        } finally {
            if (b !== bmp) b.recycle()
        }
    }

    /** JPG saydamlık tutmaz: beyaz zemine çizilir (yoksa saydam yerler siyah çıkar). */
    private fun flatten(src: Bitmap): Bitmap {
        val b = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return b
    }

    /** Her resim bir A4 sayfası (resmin yönüne göre dikey/yatay), sayfaya sığdırılır. */
    private fun imagesToPdf(app: Context, j: Job, uris: List<Uri>, names: List<String>): File {
        val doc = PdfDocument()
        val f = tmp(app, "pdf")
        try {
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            for ((i, u) in uris.withIndex()) {
                if (j.cancel) throw Net.CancelledException()
                // A4 için 200 dpi yeter (en uzun kenar 2339 px); PDF şişmesin, bellek yetsin
                val bmp = decode(app, u, "none", 100, 2339)
                try {
                    val land = bmp.width > bmp.height
                    val pw = if (land) 842 else 595
                    val ph = if (land) 595 else 842
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                    val c = page.canvas
                    c.drawColor(Color.WHITE)
                    val s = minOf(pw.toFloat() / bmp.width, ph.toFloat() / bmp.height)
                    val w = bmp.width * s
                    val h = bmp.height * s
                    c.drawBitmap(bmp, null, RectF((pw - w) / 2, (ph - h) / 2, (pw + w) / 2, (ph + h) / 2), paint)
                    doc.finishPage(page)
                } finally {
                    bmp.recycle()
                }
                j.progress = (i + 1).toDouble() / uris.size
                bump()
            }
            f.outputStream().use { doc.writeTo(it) }
            return f
        } catch (e: Exception) {
            f.delete()
            throw e
        } finally {
            doc.close()
        }
    }

    private fun pdfToImages(app: Context, j: Job, u: Uri, name: String, o: Opts) {
        // PdfRenderer konumlanabilir dosya ister: sağlayıcı vermezse önbelleğe kopyalanır
        var copy: File? = null
        val pfd: ParcelFileDescriptor = try {
            app.contentResolver.openFileDescriptor(u, "r") ?: throw IOException()
        } catch (e: Exception) {
            val c = tmp(app, "pdf")
            copy = c
            (app.contentResolver.openInputStream(u) ?: throw IOException("PDF okunamadı")).use { inp -> c.outputStream().use { inp.copyTo(it) } }
            ParcelFileDescriptor.open(c, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        try {
            val r = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                throw IOException("PDF parola korumalı")
            } catch (e: IOException) {
                throw IOException("PDF açılamadı (bozuk olabilir)")
            }
            r.use { pr ->
                val n = pr.pageCount
                if (n == 0) throw IOException("PDF'te sayfa yok")
                val digits = n.toString().length
                val fmt = if (o.fmt == "jpg") "jpg" else "png"
                for (i in 0 until n) {
                    if (j.cancel) throw Net.CancelledException()
                    j.stage = "Sayfa ${i + 1}/$n"
                    j.progress = i.toDouble() / n
                    bump()
                    pr.openPage(i).use { page ->
                        var w = page.width * o.dpi / 72.0
                        var h = page.height * o.dpi / 72.0
                        // Bellek: en fazla ~24 MP
                        val s = minOf(1.0, Math.sqrt(24_000_000.0 / (w * h)))
                        w *= s; h *= s
                        val bmp = Bitmap.createBitmap(max(1, w.roundToInt()), max(1, h.roundToInt()), Bitmap.Config.ARGB_8888)
                        try {
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val f = tmp(app, fmt)
                            f.outputStream().use { encode(bmp, fmt, 90, it) }
                            save(app, j, stem(name) + "_s" + (i + 1).toString().padStart(digits, '0') + "." + fmt, mimeOfFmt(fmt), f)
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        } finally {
            try { pfd.close() } catch (e: Exception) {}
            copy?.delete()
        }
    }
}
