package com.yunus.tessa

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Dönüştür ekranı: dosya seç (ya da Paylaş > "Dönüştür (Tessa)"), türe göre hedefler, seçenekler, sonuçlar (Aç / Paylaş).
 * Telefonda yapılabilenler hemen yapılır; PC gerektirenler PC bağlı değilse ya da PC'deki Tessa eskiyse gri görünür.
 * Renkler ve yazı boyları ana ekranla aynı.
 */
class ConvertActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private val cBg = 0xFF1B1A2B.toInt()
    private val cCard = 0xFF26243D.toInt()
    private val cField = 0xFF322F4F.toInt()
    private val cAccent = 0xFFB9A5FF.toInt()
    private val cOnAccent = 0xFF1B1A2B.toInt()
    private val cText = 0xFFF4F3FF.toInt()
    private val cSub = 0xFFA5A3C2.toInt()
    private val cRedText = 0xFFFF9A9A.toInt()
    private val cGreen = 0xFF7BE0A4.toInt()

    private class Picked(val uri: Uri, val name: String, val kind: Conv.Kind, val size: Long)

    private val files = ArrayList<Picked>()
    private var target: String? = null
    private val opts = Conv.Opts()

    private lateinit var pcStatus: TextView
    private lateinit var filesBox: LinearLayout
    private lateinit var targetsCard: LinearLayout
    private lateinit var targetsBox: LinearLayout
    private lateinit var optsBox: LinearLayout
    private lateinit var goBtn: Button
    private lateinit var jobsCard: LinearLayout
    private lateinit var jobsBox: LinearLayout

    private var shownVersion = -1
    private var shownOnline: Boolean? = null
    private var shownCaps = ""

    private val tick = object : Runnable {
        override fun run() {
            Conv.checkTimeouts()
            if (State.online && System.currentTimeMillis() - Conv.capsAt > 60000) Conv.refreshCaps(this@ConvertActivity)
            val capsKey = (Conv.caps?.targets?.sorted()?.joinToString() ?: "-") + Conv.capsOld
            if (Conv.version != shownVersion || shownOnline != State.online || capsKey != shownCaps) {
                val targetsChanged = shownOnline != State.online || capsKey != shownCaps
                shownVersion = Conv.version
                shownOnline = State.online
                shownCaps = capsKey
                refreshPc()
                if (targetsChanged) renderTargets()
                renderJobs()
            }
            handler.postDelayed(this, 700)
        }
    }

    // ---------------- Görünüm yardımcıları (MainActivity ile aynı görünüm) ----------------
    private fun shape(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radiusDp).toFloat()
        return g
    }

    private fun ripple(color: Int, radiusDp: Int) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(0x33FFFFFF), shape(color, radiusDp), null
    )

    private fun label(text: String, size: Float, bold: Boolean = false, color: Int = cText): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        t.setPadding(0, dp(2), 0, dp(2))
        return t
    }

    private fun card(vararg views: View): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = shape(cCard, 22)
        c.setPadding(dp(18), dp(16), dp(18), dp(16))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        c.layoutParams = lp
        for (v in views) c.addView(v)
        return c
    }

    private fun button(text: String, primary: Boolean = false, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 15f
        b.stateListAnimator = null
        b.setTextColor(if (primary) cOnAccent else cText)
        b.background = ripple(if (primary) cAccent else cField, 16)
        b.minimumHeight = dp(48)
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        b.layoutParams = lp
        return b
    }

    /** Küçük düğme (satır içi). */
    private fun small(text: String, onClick: () -> Unit): TextView {
        val t = label(text, 14f, true, cAccent)
        t.gravity = Gravity.CENTER
        t.background = ripple(cField, 14)
        t.setPadding(dp(12), dp(8), dp(12), dp(8))
        t.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.leftMargin = dp(6)
        t.layoutParams = lp
        return t
    }

    /** Yatay seçenek çipleri. */
    private fun chips(options: List<Pair<String, String>>, current: String, onPick: (String) -> Unit): HorizontalScrollView {
        val sv = HorizontalScrollView(this)
        sv.isHorizontalScrollBarEnabled = false
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        val views = ArrayList<Pair<String, TextView>>()
        fun paint(sel: String) {
            for ((k, v) in views) {
                val on = k == sel
                v.setTextColor(if (on) cOnAccent else cText)
                v.background = ripple(if (on) cAccent else cField, 14)
            }
        }
        for ((key, text) in options) {
            val t = label(text, 14f, true)
            t.setPadding(dp(14), dp(8), dp(14), dp(8))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = dp(6)
            t.layoutParams = lp
            t.setOnClickListener { onPick(key); paint(key) }
            views.add(key to t)
            r.addView(t)
        }
        paint(current)
        sv.addView(r)
        sv.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.topMargin = dp(6) }
        return sv
    }

    private fun sub(text: String, top: Int = 10): TextView {
        val t = label(text, 13f, false, cSub)
        t.setPadding(0, dp(top), 0, dp(2))
        return t
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    // ---------------- Kuruluş ----------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cBg

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(20), dp(16), dp(24))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val back = label("‹", 30f, true, cText)
        back.setPadding(dp(6), 0, dp(14), 0)
        back.setOnClickListener { finish() }
        head.addView(back)
        head.addView(label("Dönüştür", 26f, true))
        head.setPadding(0, 0, 0, dp(6))
        col.addView(head)

        pcStatus = label("", 13f, false, cSub)
        pcStatus.setPadding(dp(6), 0, dp(6), dp(12))
        col.addView(pcStatus)

        // Dosyalar
        filesBox = LinearLayout(this)
        filesBox.orientation = LinearLayout.VERTICAL
        val pick = button("Dosya seç", primary = true) { pickFiles() }
        col.addView(card(label("Dosyalar", 17f, true), filesBox, pick))

        // Hedefler + seçenekler
        targetsBox = LinearLayout(this)
        targetsBox.orientation = LinearLayout.VERTICAL
        optsBox = LinearLayout(this)
        optsBox.orientation = LinearLayout.VERTICAL
        goBtn = button("Dönüştür", primary = true) { go() }
        targetsCard = card(label("Neye dönüştürülsün?", 17f, true), targetsBox, optsBox, goBtn)
        col.addView(targetsCard)

        // Sonuçlar
        jobsBox = LinearLayout(this)
        jobsBox.orientation = LinearLayout.VERTICAL
        jobsCard = card(label("Sonuçlar", 17f, true), jobsBox,
            sub("Kayıt yeri: İndirilenler/Tessa, resimler Resimler/Tessa. Hepsi Geçmiş'te de görünür."))
        col.addView(jobsCard)

        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        sv.isFillViewport = true
        sv.addView(col)
        setContentView(sv)

        if (Prefs.token(this).isNotEmpty()) {
            ShareFlow.ensureService(this) // PC'den gelecek sonuçları alan bağlantı açık olsun
            Conv.refreshCaps(this, true)
        }
        addFromIntent(intent)
        renderFiles()
        renderTargets()
        renderJobs()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        addFromIntent(intent)
        renderFiles()
        renderTargets()
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    /** Paylaş menüsünden gelen dosyalar. */
    @Suppress("DEPRECATION")
    private fun addFromIntent(i: Intent?) {
        if (i == null) return
        val uris = ArrayList<Uri>()
        if (i.action == Intent.ACTION_SEND) {
            val u: Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
            if (u != null) uris.add(u)
        } else if (i.action == Intent.ACTION_SEND_MULTIPLE) {
            val l: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            if (l != null) uris.addAll(l)
        }
        if ((i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE) && uris.isEmpty()) {
            toast("Dönüştürülecek dosya yok")
            return
        }
        addUris(uris)
    }

    private fun addUris(uris: List<Uri>) {
        var bad = 0
        for (u in uris) {
            if (files.size >= 50) { toast("En fazla 50 dosya"); break }
            if (files.any { it.uri == u }) continue
            val name = Conv.nameOf(this, u)
            val k = Conv.kindOf(name)
            if (k == Conv.Kind.OTHER) { bad++; continue }
            val size = try {
                contentResolver.query(u, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
                } ?: -1L
            } catch (e: Exception) { -1L }
            files.add(Picked(u, name, k, size))
        }
        if (bad > 0) toast(if (bad == 1) "1 dosyanın türü dönüştürülemiyor" else "$bad dosyanın türü dönüştürülemiyor")
    }

    private fun pickFiles() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 91)
        } catch (e: Exception) {
            toast("Dosya seçici açılamadı")
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 91 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        else data.data?.let { uris.add(it) }
        for (u in uris) {
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
        }
        addUris(uris)
        renderFiles()
        renderTargets()
    }

    // ---------------- Çizim ----------------

    private fun refreshPc() {
        pcStatus.text = when {
            Prefs.token(this).isEmpty() -> "PC ile eşleşmedi: sadece telefonda yapılabilenler kullanılabilir."
            !State.online -> "PC bağlı değil: PC gerektiren seçenekler gri. Telefonda yapılabilenler çalışır."
            Conv.capsOld -> "PC'deki Tessa eski: PC dönüşümleri için PC'de Ayarlar > Güncelle'ye bas."
            Conv.caps == null -> "PC bağlı · PC'nin yapabildikleri soruluyor..."
            else -> "PC bağlı: " + Prefs.pcName(this)
        }
    }

    private fun renderFiles() {
        filesBox.removeAllViews()
        if (files.isEmpty()) {
            filesBox.addView(sub("Dönüştürmek istediğin dosyaları seç. Fotoğraflar, PDF'ler, Office belgeleri, ses ve video olabilir.", 4))
            return
        }
        val t = Conv.find(target)
        val order = t != null && t.multi && files.size > 1
        for ((i, f) in files.withIndex()) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.background = shape(cField, 14)
            r.setPadding(dp(12), dp(8), dp(4), dp(8))
            r.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .also { it.topMargin = dp(6) }
            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            texts.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val n = label(f.name, 14f)
            n.maxLines = 1
            n.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            texts.addView(n)
            texts.addView(label(Conv.kindLabel(f.kind) + (if (f.size >= 0) " · " + History.fmtSize(f.size) else ""), 12f, false, cSub))
            r.addView(texts)
            if (order) {
                if (i > 0) r.addView(small("↑") { val x = files.removeAt(i); files.add(i - 1, x); renderFiles() })
                if (i < files.size - 1) r.addView(small("↓") { val x = files.removeAt(i); files.add(i + 1, x); renderFiles() })
            }
            val x = label("✕", 16f, false, cSub)
            x.setPadding(dp(14), dp(6), dp(12), dp(6))
            x.setOnClickListener { files.removeAt(i); renderFiles(); renderTargets() }
            r.addView(x)
            filesBox.addView(r)
        }
        if (files.size > 1) {
            val clear = label("Hepsini kaldır", 13f, true, cAccent)
            clear.setPadding(dp(4), dp(10), dp(4), dp(2))
            clear.setOnClickListener { files.clear(); target = null; renderFiles(); renderTargets() }
            filesBox.addView(clear)
        }
    }

    private fun renderTargets() {
        targetsBox.removeAllViews()
        optsBox.removeAllViews()
        if (files.isEmpty()) {
            targetsCard.visibility = View.GONE
            return
        }
        targetsCard.visibility = View.VISIBLE
        val kinds = files.map { it.kind }.toSet()
        val list = Conv.TARGETS.filter { t -> kinds.all { t.kinds.contains(it) } && (!t.multi || files.size >= t.minFiles) }
        if (list.isEmpty()) {
            targetsBox.addView(sub("Bu dosyaların hepsine uyan bir dönüşüm yok. Farklı türleri ayrı ayrı dönüştür.", 6))
            target = null
            updateGo()
            return
        }
        if (list.none { it.id == target && Conv.pcReason(it) == null }) target = null
        for (t in list) {
            val reason = Conv.pcReason(t)
            val on = t.id == target
            val r = LinearLayout(this)
            r.orientation = LinearLayout.VERTICAL
            r.background = ripple(if (on) cAccent else cField, 14)
            r.setPadding(dp(14), dp(10), dp(14), dp(10))
            r.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .also { it.topMargin = dp(6) }
            val title = if (t.multi) "${t.label} (${files.size} dosya → 1)" else t.label
            r.addView(label(title, 15f, true, if (on) cOnAccent else if (reason != null) cSub else cText))
            r.addView(label(reason ?: if (t.local) "Telefonda yapılır" else "PC'de yapılır, sonuç telefona gelir", 12f, false,
                if (on) cOnAccent else if (reason != null) cRedText else cSub))
            r.alpha = if (reason != null) 0.6f else 1f
            r.isEnabled = reason == null
            r.setOnClickListener {
                if (reason != null) { toast(reason); return@setOnClickListener }
                target = t.id
                renderTargets()
                renderFiles()
            }
            targetsBox.addView(r)
        }
        renderOpts()
        updateGo()
    }

    private fun renderOpts() {
        optsBox.removeAllViews()
        when (target) {
            "jpg", "png", "webp", "resize" -> {
                optsBox.addView(sub("Boyut"))
                val cur = when (opts.resize) { "pct" -> "p" + opts.value; "px" -> "x" + opts.value; else -> "none" }
                optsBox.addView(chips(listOf("none" to "Aynı", "p75" to "%75", "p50" to "%50", "p25" to "%25", "x1920" to "1920 px", "x1280" to "1280 px"), cur) { k ->
                    when {
                        k == "none" -> { opts.resize = "none"; opts.value = 100 }
                        k.startsWith("p") -> { opts.resize = "pct"; opts.value = k.substring(1).toInt() }
                        else -> { opts.resize = "px"; opts.value = k.substring(1).toInt() }
                    }
                })
                if (target != "png") quality()
                if (target == "resize") optsBox.addView(sub("Aynı biçimde kaydedilir (HEIC ve diğerleri JPG olur)."))
            }
            "imgpdf" -> optsBox.addView(sub(if (files.size > 1) "Her resim bir A4 sayfası olur. Sırayı yukarıdaki ↑ ↓ ile değiştir." else "Resim A4 sayfasına sığdırılır."))
            "pdfimg" -> {
                optsBox.addView(sub("Biçim"))
                optsBox.addView(chips(listOf("png" to "PNG", "jpg" to "JPG"), opts.fmt) { opts.fmt = it })
                optsBox.addView(sub("Çözünürlük"))
                optsBox.addView(chips(listOf("96" to "96 dpi", "150" to "150 dpi", "300" to "300 dpi"), opts.dpi.toString()) { opts.dpi = it.toInt() })
                optsBox.addView(sub("Her sayfa ayrı resim olur (Resimler/Tessa)."))
            }
            "merge" -> optsBox.addView(sub("PDF'ler yukarıdaki sırayla birleşir. Sırayı ↑ ↓ ile değiştir."))
            "split" -> optsBox.addView(sub("Her sayfa ayrı bir PDF olarak gelir."))
            "range" -> {
                optsBox.addView(sub("Sayfalar (ör. 2-5, 7)"))
                val e = EditText(this)
                e.setText(opts.pages)
                e.inputType = InputType.TYPE_CLASS_TEXT
                e.textSize = 16f
                e.setTextColor(cText)
                e.setHintTextColor(cSub)
                e.hint = "2-5"
                e.background = shape(cField, 14)
                e.setPadding(dp(14), dp(10), dp(14), dp(10))
                e.addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { opts.pages = s?.toString() ?: ""; updateGo() }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
                optsBox.addView(e)
            }
            "csv" -> {
                val sw = Switch(this)
                sw.text = "Tüm sayfalar (ayrı CSV'ler)"
                sw.textSize = 15f
                sw.setTextColor(cText)
                sw.isChecked = opts.all
                sw.setPadding(0, dp(10), 0, dp(4))
                sw.setOnCheckedChangeListener { _, v -> opts.all = v }
                optsBox.addView(sw)
                optsBox.addView(sub("Kapalıyken sadece etkin sayfa çevrilir.", 2))
            }
            "docx" -> optsBox.addView(sub("Taranmış (resim olan) PDF'lerde sonuç iyi olmayabilir."))
            "v720", "v480" -> optsBox.addView(sub("Görüntü oranı korunur. Video zaten küçükse dönüştürülmez."))
        }
    }

    private fun quality() {
        val l = sub("Kalite: ${opts.quality}")
        optsBox.addView(l)
        val sb = SeekBar(this)
        sb.max = 90
        sb.progress = opts.quality - 10
        sb.progressTintList = android.content.res.ColorStateList.valueOf(cAccent)
        sb.thumbTintList = android.content.res.ColorStateList.valueOf(cAccent)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { opts.quality = p + 10; l.text = "Kalite: ${opts.quality}" }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        optsBox.addView(sb)
    }

    private fun updateGo() {
        val t = Conv.find(target)
        val ok = t != null && files.isNotEmpty() && Conv.pcReason(t) == null && !(t.id == "range" && opts.pages.isBlank())
        goBtn.isEnabled = ok
        goBtn.alpha = if (ok) 1f else 0.5f
        goBtn.text = if (t == null) "Önce bir hedef seç" else if (t.id == "range" && opts.pages.isBlank()) "Sayfa aralığını yaz" else "Dönüştür"
    }

    private fun go() {
        val t = Conv.find(target) ?: return
        val reason = Conv.pcReason(t)
        if (reason != null) { toast(reason); return }
        val o = Conv.Opts().also {
            it.fmt = opts.fmt; it.dpi = opts.dpi; it.quality = opts.quality; it.resize = opts.resize
            it.value = opts.value; it.pages = opts.pages; it.all = opts.all
        }
        if (!t.local && Prefs.token(this).isNotEmpty()) ShareFlow.ensureService(this)
        Conv.start(this, t, files.map { it.uri }, files.map { it.name }, o)
        files.clear()
        target = null
        renderFiles()
        renderTargets()
        renderJobs()
        toast(if (t.local) "Dönüştürülüyor" else "PC'ye gönderiliyor")
    }

    private fun renderJobs() {
        jobsBox.removeAllViews()
        val jobs = Conv.jobs.toList()
        jobsCard.visibility = if (jobs.isEmpty()) View.GONE else View.VISIBLE
        for (j in jobs) {
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            box.background = shape(cField, 16)
            box.setPadding(dp(14), dp(10), dp(14), dp(10))
            box.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .also { it.topMargin = dp(8) }
            val t = label(j.label, 14f, true)
            t.maxLines = 2
            t.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            box.addView(t)
            when (j.state) {
                0 -> {
                    val line = LinearLayout(this)
                    line.orientation = LinearLayout.HORIZONTAL
                    line.gravity = Gravity.CENTER_VERTICAL
                    val st = label(j.stage + if (j.progress >= 0 && j.progress < 1) " · %" + (j.progress * 100).toInt() else "", 12f, false, cSub)
                    st.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    line.addView(st)
                    line.addView(small("İptal") { Conv.cancel(j) })
                    box.addView(line)
                    val pb = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
                    pb.max = 1000
                    pb.isIndeterminate = j.progress < 0
                    if (j.progress >= 0) pb.progress = (j.progress * 1000).toInt()
                    pb.progressTintList = android.content.res.ColorStateList.valueOf(cAccent)
                    pb.indeterminateTintList = android.content.res.ColorStateList.valueOf(cAccent)
                    pb.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(cCard)
                    pb.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(8)).also { it.topMargin = dp(6) }
                    box.addView(pb)
                }
                1 -> box.addView(label(if (j.results.size == 1) "Bitti" else "Bitti · ${j.results.size} dosya", 12f, true, cGreen))
                else -> box.addView(label(j.error ?: "Dönüştürülemedi", 13f, true, cRedText))
            }
            for (r in j.results.take(20)) box.addView(resultRow(r))
            if (j.results.size > 20) box.addView(sub("+${j.results.size - 20} dosya daha (Geçmiş'te)", 4))
            jobsBox.addView(box)
        }
    }

    private fun resultRow(r: Conv.Result): View {
        val line = LinearLayout(this)
        line.orientation = LinearLayout.HORIZONTAL
        line.gravity = Gravity.CENTER_VERTICAL
        line.setPadding(0, dp(6), 0, 0)
        val n = label(r.name, 13f)
        n.maxLines = 1
        n.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        n.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        line.addView(n)
        line.addView(small("Aç") { open(r) })
        line.addView(small("Paylaş") { share(r) })
        return line
    }

    private fun open(r: Conv.Result) {
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(r.uri, r.mime)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(i)
        } catch (e: Exception) {
            toast("Bu dosyayı açacak uygulama yok")
        }
    }

    private fun share(r: Conv.Result) {
        val i = Intent(Intent.ACTION_SEND)
        i.type = r.mime.ifEmpty { "*/*" }
        i.putExtra(Intent.EXTRA_STREAM, r.uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(Intent.createChooser(i, "Paylaş"))
        } catch (e: Exception) {
            toast("Paylaşılamadı")
        }
    }
}
