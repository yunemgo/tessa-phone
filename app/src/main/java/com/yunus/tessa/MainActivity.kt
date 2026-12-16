package com.yunus.tessa

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Ana ekran: alt menüde Ana / Geçmiş / Ayarlar. Geniş ekranda (600 dp ve üstü) Ana ile Geçmiş yan yana, menüde Ana / Ayarlar.
 *  - Ana: uyarı şeridi, durum ("Bağlı: PC · ağ"), büyük butonlar, aktarım kartı, kaçırılanlar, son gelenler.
 *  - Geçmiş: tarihe göre gruplu, süzgeçler, öğe başına Aç / Paylaş / Tekrar gönder / Sil.
 *  - Ayarlar: eşleştirme, bağlantı ayrıntıları (IP, parmak izi), otomatik ekran görüntüsü, arka plan, bildirim, kutucuk...
 */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var ticks = 0
    private val refresh = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 500)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // Tessa Win ile aynı lavanta koyu tema
    private val cBg = 0xFF1B1A2B.toInt()
    private val cCard = 0xFF26243D.toInt()
    private val cField = 0xFF322F4F.toInt()
    private val cAccent = 0xFFB9A5FF.toInt()
    private val cOnAccent = 0xFF1B1A2B.toInt()
    private val cText = 0xFFF4F3FF.toInt()
    private val cSub = 0xFFA5A3C2.toInt()
    private val cRedCard = 0xFF3D2030.toInt()
    private val cRedText = 0xFFFF9A9A.toInt()
    private val cGreen = 0xFF7BE0A4.toInt()
    private val cYellow = 0xFFFFC857.toInt()

    // Sayfalar
    private var wide = false
    private var tab = 0 // 0 Ana, 1 Geçmiş, 2 Ayarlar
    private lateinit var pageHome: View
    private lateinit var pageHistory: ScrollView
    private lateinit var pageSettings: ScrollView
    private lateinit var scroll: ScrollView // Ayarlar (arka plan ve eşleştirme kartlarına kaydırmak için)
    private val navBtns = ArrayList<Pair<Int, TextView>>()

    // Ana
    private lateinit var warnStrip: TextView
    private var warnTarget: View? = null
    private lateinit var dotView: View
    private lateinit var statusView: TextView
    private lateinit var statusSub: TextView
    private lateinit var recentList: LinearLayout
    private var recentShown = -1

    // Aktarım kartı
    private lateinit var txCard: LinearLayout
    private lateinit var txTitle: TextView
    private lateinit var txName: TextView
    private lateinit var txInfo: TextView
    private lateinit var txBar: android.widget.ProgressBar
    private lateinit var txClose: TextView
    private lateinit var txCancel: Button

    // Geçmiş
    private lateinit var histList: LinearLayout
    private var histFilter = 0 // 0 Hepsi, 1 Gelen, 2 Giden, 3 Görsel, 4 Belge, 5 Metin
    private val filterBtns = ArrayList<TextView>()
    private var histShown = -1
    private var histLimit = 100
    private val existsCache = java.util.concurrent.ConcurrentHashMap<Long, Boolean>() // arka planda da yazılır
    private var pendingDelete = -1L

    // Ayarlar: bağlantı ayrıntıları
    private lateinit var detailText: TextView

    // Ayarlar: otomatik ekran görüntüsü
    private lateinit var shotCard: LinearLayout
    private lateinit var shotSwitch: Switch
    private lateinit var shotWarn: TextView
    private lateinit var shotPermBtn: Button
    private var shotAskAt = 0L
    private var pendingLastShot = false

    // "Arka planda çalışma" kartı
    private lateinit var bgCard: LinearLayout
    private lateinit var bgBattery: TextView
    private lateinit var bgBatteryBtn: Button
    private lateinit var bgRestrict: TextView
    private lateinit var bgRestrictBtn: Button
    private lateinit var bgOemBox: LinearLayout
    private lateinit var bgOemState: TextView
    private lateinit var bgOemDoneBtn: Button
    private lateinit var bgAllOk: TextView
    private lateinit var bgHideBtn: Button
    private var bgForce = false // kullanıcı butondan açtı: her şey tamam olsa da göster

    // Bildirimler kapalı uyarısı (kart ya da "Bildirimsiz kullan" sonrası alttaki küçük yazı)
    private lateinit var notifCard: LinearLayout
    private lateinit var notifText: TextView
    private lateinit var notifHint: TextView
    private var notifProblem = Notif.Problem.NONE
    private var notifAskAt = 0L // butonla izin penceresi istendiği an (pencere hiç açılmadıysa ayarlara geç)

    // Hızlı ayar kutucuğu kartı
    private lateinit var tileText: TextView
    private lateinit var tileBtn: Button

    // "Sen yokken X dosya geldi"
    private lateinit var missedCard: LinearLayout
    private lateinit var missedTitle: TextView
    private lateinit var missedList: LinearLayout
    private var missedShown = "-"

    // Eşleştirme. İlk açılış sırası: bildirim izni > arka plan penceresi > eşleştirme kartı
    private lateinit var pairCard: LinearLayout
    private lateinit var codeInput: EditText
    private lateinit var ipInput: EditText
    private var pairNext = false // "Ayarla" seçildi: arka plan ayarları bitince eşleştirmeye geç

    // ---------------- Görünüm yardımcıları ----------------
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

    private fun inputField(hint: String, type: Int, size: Float): EditText {
        val e = EditText(this)
        e.hint = hint
        e.inputType = type
        e.textSize = size
        e.setTextColor(cText)
        e.setHintTextColor(cSub)
        e.background = shape(cField, 14)
        e.setPadding(dp(14), dp(12), dp(14), dp(12))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        e.layoutParams = lp
        return e
    }

    /** Ana ekrandaki büyük kare buton: başlık + kısa açıklama. */
    private fun bigButton(title: String, sub: String, onClick: () -> Unit): LinearLayout {
        val b = LinearLayout(this)
        b.orientation = LinearLayout.VERTICAL
        b.gravity = Gravity.CENTER_VERTICAL
        b.background = ripple(cField, 18)
        b.setPadding(dp(14), dp(12), dp(14), dp(12))
        b.minimumHeight = dp(84)
        b.isClickable = true
        b.setOnClickListener { onClick() }
        b.addView(label(title, 16f, true))
        b.addView(label(sub, 12f, false, cSub))
        return b
    }

    private fun row(vararg views: View, gapDp: Int = 8): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        for ((i, v) in views.withIndex()) {
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            if (i > 0) lp.leftMargin = dp(gapDp)
            v.layoutParams = lp
            r.addView(v)
        }
        return r
    }

    private fun pageTitle(text: String): TextView {
        val t = label(text, 26f, true)
        t.setPadding(dp(6), 0, dp(6), dp(12))
        return t
    }

    private fun column(): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(24), dp(16), dp(24))
        return col
    }

    private fun scrollOf(col: View): ScrollView {
        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        sv.isFillViewport = true
        sv.addView(col)
        return sv
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    // ---------------- Kuruluş ----------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cCard
        wide = resources.configuration.screenWidthDp >= 600

        val home = buildHome()
        val history = buildHistory()
        val settings = buildSettings()
        pageHistory = scrollOf(history)
        pageSettings = scrollOf(settings)
        scroll = pageSettings

        val content = FrameLayout(this)
        content.setBackgroundColor(cBg)
        if (wide) {
            // Geniş ekran: Ana ve Geçmiş yan yana
            val two = LinearLayout(this)
            two.orientation = LinearLayout.HORIZONTAL
            val h = scrollOf(home)
            two.addView(h, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            two.addView(pageHistory, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            pageHome = two
        } else {
            pageHome = scrollOf(home)
            content.addView(pageHistory)
        }
        content.addView(pageHome, 0)
        content.addView(pageSettings)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(cBg)
        root.addView(content, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(buildNav())
        setContentView(root)

        tab = savedInstanceState?.getInt("tab") ?: tabFromIntent(intent) ?: 0
        showTab(tab)

        // Eski sürümler izni her açılışta istiyordu: arka plan sorusunu görmüş kullanıcıya izin zaten sorulmuştur
        if (Prefs.bgAsked(this)) Prefs.setNotifAsked(this)
        if (Build.VERSION.SDK_INT >= 33 && !Prefs.notifAsked(this) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Sadece ilk açılışta bir kez; sonrası "Bildirimleri aç" butonuyla.
            // Arka plan sorusu bildirim izni penceresi kapanınca gelir (üst üste binmesin)
            Prefs.setNotifAsked(this)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            handler.post { askBackgroundOnce() }
        }
        Net.pin = Prefs.pin(this)
        ShareActivity.cleanOld(this) // yarıda kalmış gönderimlerin 24 saatten eski kopyaları
        if (Prefs.token(this).isNotEmpty()) startBridge(false)
        checkUpdate(false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tabFromIntent(intent)?.let { showTab(it) }
    }

    private fun tabFromIntent(i: Intent?): Int? = when (i?.getStringExtra("tab")) {
        "history" -> if (wide) 0 else 1
        "settings" -> 2
        else -> null
    }

    private fun buildNav(): LinearLayout {
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setBackgroundColor(cCard)
        nav.setPadding(dp(8), dp(6), dp(8), dp(6))
        val items = if (wide) listOf(0 to "Ana", 2 to "Ayarlar") else listOf(0 to "Ana", 1 to "Geçmiş", 2 to "Ayarlar")
        for ((t, name) in items) {
            val b = TextView(this)
            b.text = name
            b.textSize = 15f
            b.gravity = Gravity.CENTER
            b.minHeight = dp(44)
            b.setOnClickListener { showTab(t) }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.leftMargin = dp(4)
            lp.rightMargin = dp(4)
            nav.addView(b, lp)
            navBtns.add(t to b)
        }
        return nav
    }

    private fun showTab(t: Int) {
        tab = if (wide && t == 1) 0 else t
        pageHome.visibility = if (tab == 0) View.VISIBLE else View.GONE
        if (!wide) pageHistory.visibility = if (tab == 1) View.VISIBLE else View.GONE
        pageSettings.visibility = if (tab == 2) View.VISIBLE else View.GONE
        for ((k, b) in navBtns) {
            val on = k == tab
            b.setTextColor(if (on) cOnAccent else cSub)
            b.background = if (on) shape(cAccent, 16) else null
            b.setTypeface(null, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
        if (tab == 1 || wide) refreshHistory(true)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != 0) showTab(0) else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    // ---------------- Ana ----------------
    private fun buildHome(): LinearLayout {
        val col = column()
        col.addView(pageTitle("Tessa Phone"))

        // Dikkat isteyen ayar varsa: dokununca Ayarlar'da ilgili karta gider
        warnStrip = label("", 14f, true, cRedText)
        warnStrip.background = ripple(cRedCard, 16)
        warnStrip.setPadding(dp(16), dp(12), dp(16), dp(12))
        warnStrip.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.bottomMargin = dp(12) }
        warnStrip.visibility = View.GONE
        warnStrip.setOnClickListener {
            showTab(2)
            val target = warnTarget
            if (target != null) {
                if (target === bgCard) bgForce = true
                refreshBg()
                scroll.post { scroll.smoothScrollTo(0, target.top) }
            }
        }
        col.addView(warnStrip)

        // Durum
        val st = LinearLayout(this)
        st.orientation = LinearLayout.HORIZONTAL
        st.gravity = Gravity.CENTER_VERTICAL
        dotView = View(this)
        dotView.layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).also { it.rightMargin = dp(12) }
        dotView.background = shape(cYellow, 6)
        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        statusView = label("", 16f, true)
        statusView.setPadding(0, 0, 0, 0)
        statusSub = label("", 12f, false, cSub)
        statusSub.setPadding(0, dp(2), 0, 0)
        texts.addView(statusView)
        texts.addView(statusSub)
        st.addView(dotView)
        st.addView(texts)
        col.addView(card(st))

        // Büyük butonlar
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        grid.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.bottomMargin = dp(12) }
        grid.addView(row(
            bigButton("Dosya gönder", "Belgeler, ZIP, her şey") { pickFiles() },
            bigButton("Fotoğraf / video", "Galeriden seç") { pickMedia() }
        ))
        val r2 = row(
            bigButton("Son ekran görüntüsü", "En son alınanı gönder") { sendLastShot() },
            bigButton("Metin gönder", "PC'nin panosuna") { askSendText() }
        )
        r2.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.topMargin = dp(8) }
        grid.addView(r2)
        val r3 = row(bigButton("Dönüştür", "PDF, resim, Office, ses, video") {
            startActivity(Intent(this, ConvertActivity::class.java))
        })
        r3.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.topMargin = dp(8) }
        grid.addView(r3)
        col.addView(grid)

        // Aktarım: yüzde, hız, kalan süre, iptal
        val txHead = LinearLayout(this)
        txHead.orientation = LinearLayout.HORIZONTAL
        txHead.gravity = Gravity.CENTER_VERTICAL
        txTitle = label("", 15f, true)
        txTitle.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        txClose = TextView(this)
        txClose.text = "✕"
        txClose.textSize = 16f
        txClose.setTextColor(cSub)
        txClose.gravity = Gravity.CENTER
        txClose.background = shape(cField, 16)
        txClose.layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
        txClose.setOnClickListener { Xfer.clear(this) }
        txHead.addView(txTitle)
        txHead.addView(txClose)
        txName = label("", 12f, false, cSub)
        txName.maxLines = 1
        txName.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
        txBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        txBar.max = 1000
        txBar.progressTintList = android.content.res.ColorStateList.valueOf(cAccent)
        txBar.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(cField)
        txBar.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10)).also {
            it.topMargin = dp(8)
            it.bottomMargin = dp(4)
        }
        txInfo = label("", 12f, false, cSub)
        txCancel = button("İptal") { Xfer.cancel = true }
        txCard = card(txHead, txName, txBar, txInfo, txCancel)
        txCard.visibility = View.GONE
        col.addView(txCard)

        // Bildirim ulaşmadıysa: "Sen yokken X dosya geldi"
        buildMissedCard()
        col.addView(missedCard)

        // Son gelenler
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val ttl = label("Son gelenler", 17f, true)
        ttl.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(ttl)
        if (!wide) {
            val all = label("Tümü ›", 14f, true, cAccent)
            all.setPadding(dp(8), dp(6), dp(4), dp(6))
            all.setOnClickListener { showTab(1) }
            head.addView(all)
        }
        recentList = LinearLayout(this)
        recentList.orientation = LinearLayout.VERTICAL
        col.addView(card(head, recentList))
        return col
    }

    /** Dikkat isteyen ayarlar: şerit metni ve dokununca gidilecek kart. */
    private fun refreshWarn() {
        val issues = ArrayList<Pair<String, View>>()
        if (Prefs.token(this).isEmpty()) issues.add("PC ile eşleştir" to pairCard)
        val np = Notif.problem(this)
        if (np != Notif.Problem.NONE && !Prefs.notifSkip(this)) issues.add("Bildirimler kapalı" to notifCard)
        if (!Background.allDone(this)) issues.add("Arka planda çalışma ayarı eksik" to bgCard)
        if (Prefs.autoShot(this) && Shots.access(this) != Shots.Access.FULL) issues.add("Ekran görüntüsü için tam erişim gerekiyor" to shotCard)
        warnStrip.visibility = if (issues.isEmpty()) View.GONE else View.VISIBLE
        if (issues.isEmpty()) return
        warnTarget = issues[0].second
        warnStrip.text = if (issues.size == 1) issues[0].first + "  ›" else "${issues.size} ayar dikkat istiyor: " + issues[0].first.lowercase(Locale("tr")) + "...  ›"
    }

    /** Son gelen 5 kayıt (dosya ya da metin). */
    private fun refreshRecent() {
        if (recentShown == History.version) return
        recentShown = History.version
        recentList.removeAllViews()
        val items = History.all(this).filter { it.incoming }.takeLast(5).reversed()
        if (items.isEmpty()) {
            recentList.addView(label("Henüz bir şey gelmedi. PC'de dosyayı adaya bırak ya da Ctrl+V yap.", 13f, false, cSub))
            return
        }
        for (e in items) recentList.addView(entryRow(e, null, compact = true))
    }

    // ---------------- Geçmiş ----------------
    private fun buildHistory(): LinearLayout {
        val col = column()
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val t = pageTitle("Geçmiş")
        t.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(t)
        val folder = TextView(this)
        folder.text = "Klasörü aç"
        folder.textSize = 14f
        folder.setTextColor(cText)
        folder.background = ripple(cField, 14)
        folder.setPadding(dp(14), dp(8), dp(14), dp(8))
        folder.setOnClickListener { openFolder() }
        head.addView(folder)
        col.addView(head)

        // Süzgeçler
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        for ((i, name) in listOf("Hepsi", "Gelen", "Giden", "Görsel", "Belge", "Metin").withIndex()) {
            val c = TextView(this)
            c.text = name
            c.textSize = 14f
            c.setPadding(dp(14), dp(7), dp(14), dp(7))
            c.setOnClickListener {
                histFilter = i
                histLimit = 100
                refreshHistory(true)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = dp(6)
            chips.addView(c, lp)
            filterBtns.add(c)
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chips)
        hs.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .also { it.bottomMargin = dp(12) }
        col.addView(hs)

        histList = LinearLayout(this)
        histList.orientation = LinearLayout.VERTICAL
        col.addView(histList)
        return col
    }

    private fun matches(e: History.Entry): Boolean = when (histFilter) {
        1 -> e.incoming
        2 -> !e.incoming
        3 -> e.isMedia
        4 -> !e.isMedia && !e.isText
        5 -> e.isText
        else -> true
    }

    private fun dayLabel(t: Long): String {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val today = c.timeInMillis
        c.add(Calendar.DAY_OF_YEAR, -1)
        val yesterday = c.timeInMillis
        return when {
            t >= today -> "Bugün"
            t >= yesterday -> "Dün"
            else -> SimpleDateFormat("d MMMM yyyy, EEEE", Locale("tr")).format(Date(t))
        }
    }

    /** Listeyi yeniden çizer (geçmiş değiştiyse ya da [force]). Silinmiş dosyalar arka planda denetlenir. */
    private fun refreshHistory(force: Boolean) {
        if (!::histList.isInitialized) return
        if (!force && histShown == History.version) return
        histShown = History.version
        for ((i, c) in filterBtns.withIndex()) {
            val on = i == histFilter
            c.setTextColor(if (on) cOnAccent else cText)
            c.background = shape(if (on) cAccent else cField, 14)
        }
        val items = History.all(this).filter { matches(it) }.reversed()
        histList.removeAllViews()
        if (items.isEmpty()) {
            histList.addView(label(if (histFilter == 0) "Henüz bir aktarım yok." else "Bu süzgeçte kayıt yok.", 14f, false, cSub))
            return
        }
        var day = ""
        for (e in items.take(histLimit)) {
            val d = dayLabel(e.time)
            if (d != day) {
                day = d
                val h = label("— $d —", 13f, true, cSub)
                h.setPadding(dp(4), dp(10), 0, dp(4))
                histList.addView(h)
            }
            histList.addView(entryRow(e, existsCache[e.id], compact = false))
        }
        if (items.size > histLimit) {
            histList.addView(button("Daha fazla göster (${items.size - histLimit})") {
                histLimit += 100
                refreshHistory(true)
            })
        }
        // Dosyası silinmiş kayıtları bul ("silindi" yazsın): diskten okuma, arka planda
        val unknown = items.take(histLimit).filter { !it.isText && !existsCache.containsKey(it.id) }
        if (unknown.isNotEmpty()) {
            val app = applicationContext
            Thread {
                for (e in unknown) existsCache[e.id] = History.exists(app, e.uri)
                runOnUiThread {
                    refreshHistory(true)
                    recentShown = -1
                }
            }.start()
        }
    }

    /** Bir geçmiş satırı: yön oku, ad ya da metin, saat/boyut, "silindi"; dokununca aç (metinse kopyala), ⋮ menü. */
    private fun entryRow(e: History.Entry, exists: Boolean?, compact: Boolean): View {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.background = ripple(cField, 14)
        r.setPadding(dp(12), dp(10), dp(4), dp(10))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(6)
        r.layoutParams = lp

        val arrow = label(if (e.incoming) "↓" else "↑", 18f, true, if (e.incoming) cGreen else cAccent)
        arrow.setPadding(0, 0, dp(10), 0)
        r.addView(arrow)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        texts.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val gone = exists == false
        val main = label(if (e.isText) "“" + e.text!!.trim().replace('\n', ' ') + "”" else e.name, 14f, false, if (gone) cSub else cText)
        main.setPadding(0, 0, 0, 0)
        main.maxLines = if (e.isText) 2 else 1
        main.ellipsize = if (e.isText) android.text.TextUtils.TruncateAt.END else android.text.TextUtils.TruncateAt.MIDDLE
        if (gone) main.paintFlags = main.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        texts.addView(main)
        val time = SimpleDateFormat(if (compact) "d MMM HH:mm" else "HH:mm", Locale("tr")).format(Date(e.time))
        val meta = ArrayList<String>()
        meta.add(time)
        if (e.conv) meta.add("Dönüştürüldü")
        if (e.isText) meta.add("Metin · dokun: kopyala") else if (e.size >= 0) meta.add(History.fmtSize(e.size))
        if (gone) meta.add(if (e.incoming) "silindi" else "silindi ya da erişilemiyor")
        val sub = label(meta.joinToString(" · "), 12f, false, if (gone) cRedText else cSub)
        sub.setPadding(0, dp(2), 0, 0)
        texts.addView(sub)
        r.addView(texts)

        val more = label("⋮", 20f, true, cSub)
        more.gravity = Gravity.CENTER
        more.setPadding(dp(12), dp(4), dp(12), dp(4))
        more.setOnClickListener { entryMenu(e, more) }
        r.addView(more)

        r.setOnClickListener { openEntry(e) }
        return r
    }

    private fun entryMenu(e: History.Entry, anchor: View) {
        val m = PopupMenu(this, anchor)
        if (e.isText) m.menu.add(0, 1, 0, "Kopyala") else m.menu.add(0, 1, 0, "Aç")
        m.menu.add(0, 2, 1, "Paylaş")
        m.menu.add(0, 3, 2, if (e.incoming) "PC'ye gönder" else "Tekrar gönder")
        m.menu.add(0, 4, 3, "Sil")
        m.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                1 -> openEntry(e)
                2 -> shareEntry(e)
                3 -> resendEntry(e)
                4 -> deleteEntry(e)
            }
            true
        }
        m.show()
    }

    /** Metinse kopyala; dosyaysa aç (yoksa "bulunamadı"). */
    private fun openEntry(e: History.Entry) {
        val t = e.text
        if (t != null) {
            TextIn.copy(this, t)
            return
        }
        val u = e.uri ?: return
        val app = applicationContext
        Thread {
            val ok = History.exists(app, u)
            runOnUiThread {
                if (!ok) {
                    existsCache[e.id] = false
                    refreshHistory(true)
                    toast("Dosya bulunamadı (silinmiş ya da artık erişilemiyor)")
                    return@runOnUiThread
                }
                val view = Intent(Intent.ACTION_VIEW)
                view.setDataAndType(Uri.parse(u), e.mime.ifEmpty { "*/*" })
                view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    startActivity(view)
                } catch (x: Exception) {
                    toast("Bu dosyayı açacak uygulama yok")
                }
            }
        }.start()
    }

    private fun shareEntry(e: History.Entry) {
        val i = Intent(Intent.ACTION_SEND)
        val t = e.text
        if (t != null) {
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, t)
        } else {
            val u = e.uri ?: return
            i.type = e.mime.ifEmpty { "*/*" }
            i.putExtra(Intent.EXTRA_STREAM, Uri.parse(u))
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(i, "Paylaş"))
        } catch (x: Exception) {
            toast("Paylaşılamadı")
        }
    }

    private fun resendEntry(e: History.Entry) {
        if (!requirePaired()) return
        val t = e.text
        if (t != null) {
            Sender.sendText(this, t)
            return
        }
        val u = e.uri ?: return
        val app = applicationContext
        Thread {
            val ok = History.exists(app, u)
            runOnUiThread {
                if (!ok) toast("Dosyaya artık erişilemiyor, tekrar gönderilemez")
                else ShareActivity.copyAndSend(this, listOf(Uri.parse(u)), null, false, false)
            }
        }.start()
    }

    /**
     * Sil: Tessa'nın kaydettiği (gelen) ve hâlâ duran dosyada "Sadece listeden kaldır / Dosyayı da sil" diye sorar.
     * Gönderilen dosyalar ve metinler sadece listeden kalkar (telefondaki asıl dosyaya dokunulmaz).
     */
    private fun deleteEntry(e: History.Entry) {
        val b = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        val own = e.incoming && !e.isText && existsCache[e.id] != false && e.uri != null
        if (own) {
            b.setTitle("Sil: " + e.name)
                .setItems(arrayOf("Sadece listeden kaldır", "Dosyayı da sil")) { _, which ->
                    if (which == 0) removeEntry(e) else deleteFile(e)
                }
                .setNegativeButton("Vazgeç", null)
        } else {
            b.setTitle("Listeden kaldırılsın mı?")
                .setMessage(if (e.isText) "Metin geçmişten silinir." else "Telefondaki dosyaya dokunulmaz, sadece geçmişten kalkar.")
                .setPositiveButton("Kaldır") { _, _ -> removeEntry(e) }
                .setNegativeButton("Vazgeç", null)
        }
        b.show()
    }

    private fun removeEntry(e: History.Entry) {
        History.remove(this, e.id)
        existsCache.remove(e.id)
        refreshHistory(true)
    }

    private fun deleteFile(e: History.Entry) {
        val u = Uri.parse(e.uri ?: return)
        try {
            contentResolver.delete(u, null, null)
            removeEntry(e)
            toast("Dosya silindi")
        } catch (se: SecurityException) {
            // Uygulama yeniden kurulduysa dosya artık "bizim" sayılmaz: sistem onay penceresi
            try {
                val sender = if (Build.VERSION.SDK_INT >= 30) MediaStore.createDeleteRequest(contentResolver, listOf(u)).intentSender
                else (se as? android.app.RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
                if (sender == null) {
                    toast("Dosya silinemedi")
                    return
                }
                pendingDelete = e.id
                @Suppress("DEPRECATION")
                startIntentSenderForResult(sender, 80, null, 0, 0, 0)
            } catch (x: Exception) {
                toast("Dosya silinemedi")
            }
        } catch (x: Exception) {
            toast("Dosya silinemedi")
        }
    }

    /** Dosyalar uygulamasında İndirilenler/Tessa; açılamazsa İndirilenler. */
    private fun openFolder() {
        val tries = ArrayList<Intent>()
        val doc = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FTessa")
        tries.add(Intent(Intent.ACTION_VIEW).setDataAndType(doc, "vnd.android.document/directory")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        tries.add(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
        for (i in tries) {
            try {
                startActivity(i)
                return
            } catch (x: Exception) {
            }
        }
        toast("Dosyalar uygulaması açılamadı: Dosyalar > İndirilenler > Tessa")
    }

    // ---------------- Ayarlar ----------------
    private fun buildSettings(): LinearLayout {
        val col = column()
        col.addView(pageTitle("Ayarlar"))

        // Bildirimler kapalı uyarısı: en üstte
        buildNotifCard()
        col.addView(notifCard)

        // Arka planda çalışma: gereken ayarlar tamamlanana kadar üstte durur
        buildBgCard()
        col.addView(bgCard)

        // Eşleştirme
        codeInput = inputField("Eşleşme kodu", InputType.TYPE_CLASS_NUMBER, 24f)
        codeInput.gravity = Gravity.CENTER
        ipInput = inputField("PC IP adresi (boş bırak, kendisi bulur)", InputType.TYPE_CLASS_PHONE, 14f)
        pairCard = card(
            label("Eşleştirme", 17f, true),
            label(
                "PC'de Tessa'nın kurulum sihirbazındaki ya da Ayarlar'daki " +
                    "(adanın üstüne gel > sağ üstteki dişli) 6 haneli kodu yaz.",
                13f, false, cSub
            ),
            codeInput,
            ipInput,
            button("Eşleştir", true) { doPair() }
        )
        col.addView(pairCard)

        // Bağlantı ayrıntıları: IP ve parmak izi burada (ana ekranda ağ adı)
        detailText = label("", 13f, false, cSub)
        col.addView(card(label("Bağlantı ayrıntıları", 17f, true), detailText))

        // Otomatik ekran görüntüsü
        buildShotCard()
        col.addView(shotCard)

        // Eylemler
        col.addView(
            card(
                button("Arka planda çalışma") { showBgCard() },
                button("Bağlantıyı yeniden başlat") { startBridge(true) },
                button("Güncellemeyi denetle") { checkUpdate(true) },
                button("Uygulamayı kapat") { closeApp() }
            )
        )

        // Hızlı ayar kutucuğu: Android 13+ (Huawei/Honor hariç) butonla eklenir, diğerlerinde elle ekleme tarifi
        tileText = label("", 13f, false, cSub)
        tileBtn = button("Hızlı ayarlara ekle", true) { addTile() }
        col.addView(card(label("Hızlı ayar kutucuğu", 17f, true), tileText, tileBtn))
        refreshTile()

        col.addView(
            card(
                label("Nasıl kullanılır", 17f, true),
                label(
                    "Cihazdan PC'ye: Ana ekrandaki butonlar ya da herhangi bir uygulamada Paylaş > Tessa. Metin PC'nin panosuna kopyalanır.\n\n" +
                        "PC'den cihaza: dosyayı adaya bırak ya da Ctrl+V yap (dosya, ekran görüntüsü ya da metin). " +
                        "Görseller Galeri'de 'Tessa' albümüne, videolar Filmler > Tessa'ya, diğer dosyalar Dosyalar > İndirilenler > Tessa klasörüne iner. " +
                        "Gelen metin 'Metin geldi' bildirimiyle gelir; Kopyala'ya bas.",
                    13f, false, cSub
                )
            )
        )

        // "Bildirimsiz kullan" dendiyse: altta küçük, dokununca ayarı açan yazı
        notifHint = label("Bildirimler kapalı (açmak için dokun)", 12f, false, cRedText)
        notifHint.gravity = Gravity.CENTER
        notifHint.setPadding(0, dp(4), 0, dp(8))
        notifHint.setOnClickListener { openNotif() }
        col.addView(notifHint)
        col.addView(label("Sürüm " + Updater.installed(this), 12f, false, cSub).also { it.gravity = Gravity.CENTER })
        return col
    }

    private fun buildShotCard() {
        shotSwitch = Switch(this)
        shotSwitch.text = "Ekran görüntülerini otomatik gönder"
        shotSwitch.textSize = 16f
        shotSwitch.setTextColor(cText)
        shotSwitch.thumbTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(cAccent, cSub)
        )
        shotSwitch.trackTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x88B9A5FF.toInt(), cField)
        )
        shotSwitch.isChecked = Prefs.autoShot(this)
        shotSwitch.setOnCheckedChangeListener { _, on ->
            Prefs.setAutoShot(this, on)
            if (on && Shots.access(this) != Shots.Access.FULL) requestShotPerm()
            refreshShots()
        }
        shotWarn = label("", 13f, false, cYellow)
        shotPermBtn = button("İzni değiştir", true) { requestShotPerm() }
        shotCard = card(
            shotSwitch,
            label(
                "Telefonda ekran görüntüsü alınca PC'ye kendiliğinden gider. Sadece Tessa bağlıyken çalışır; " +
                    "yeni görüntüyü sistem haber verir, ek pil harcamaz.",
                13f, false, cSub
            ),
            shotWarn,
            shotPermBtn
        )
        refreshShots()
    }

    private fun refreshShots() {
        if (!::shotCard.isInitialized) return
        val on = Prefs.autoShot(this)
        val acc = Shots.access(this)
        shotWarn.text = when (acc) {
            Shots.Access.PARTIAL -> "Tam erişim gerekiyor: 'Sadece seçili fotoğraflar' izniyle yeni ekran görüntüleri görünmez. " +
                "İzni değiştir'e bas ve 'Tümüne izin ver'i seç."
            else -> "Fotoğraflar izni yok: ekran görüntüleri okunamıyor."
        }
        val bad = on && acc != Shots.Access.FULL
        shotWarn.visibility = if (bad) View.VISIBLE else View.GONE
        shotPermBtn.text = if (acc == Shots.Access.PARTIAL) "İzni değiştir" else "İzin ver"
        shotPermBtn.visibility = if (bad) View.VISIBLE else View.GONE
        // Servis izlemeyi ayara ve izne göre açıp kapatsın
        if (State.running) {
            try {
                startService(Intent(this, BridgeService::class.java).setAction(BridgeService.ACTION_SHOTS))
            } catch (e: Exception) {
            }
        }
    }

    /** Fotoğraflar izni. Daha önce kalıcı reddedildiyse (pencere hiç açılmazsa) uygulama bilgisine geçer. */
    private fun requestShotPerm() {
        shotAskAt = System.currentTimeMillis()
        requestPermissions(Shots.perms(), 3)
    }

    private fun buildNotifCard() {
        notifText = label("", 13f, false, cText)
        val open = button("Bildirimleri aç", true) { openNotif() }
        val skip = button("Bildirimsiz kullan") {
            Prefs.setNotifSkip(this)
            refreshNotif()
        }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        for ((i, b) in listOf(open, skip).withIndex()) {
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.topMargin = dp(8)
            if (i == 0) lp.rightMargin = dp(4) else lp.leftMargin = dp(4)
            b.layoutParams = lp
            b.textSize = 14f
            row.addView(b)
        }
        notifCard = card(label("Bildirimler kapalı", 17f, true, cRedText), notifText, row)
        notifCard.background = shape(cRedCard, 22)
        notifCard.visibility = View.GONE
    }

    private fun refreshNotif() {
        if (!::notifHint.isInitialized) return
        notifProblem = Notif.problem(this)
        notifText.text = when (notifProblem) {
            Notif.Problem.INCOMING_SILENT ->
                "\"Gelen dosyalar\" bildirimi sessize alınmış. PC'den dosya ya da metin geldiğinde fark etmeyebilirsin."
            Notif.Problem.BRIDGE_OFF ->
                "\"Bağlantı\" bildirimi kapalı. Bildirimdeki Dosya gönder butonu görünmez."
            else ->
                "Bildirimler kapalı. PC'den dosya ya da metin geldiğinde haber veremem ve bildirimdeki Dosya gönder butonu görünmez."
        }
        val bad = notifProblem != Notif.Problem.NONE
        val skip = Prefs.notifSkip(this)
        notifCard.visibility = if (bad && !skip) View.VISIBLE else View.GONE
        notifHint.text = if (notifProblem == Notif.Problem.INCOMING_SILENT) "Gelen dosya bildirimi sessiz (açmak için dokun)"
        else "Bildirimler kapalı (açmak için dokun)"
        notifHint.visibility = if (bad && skip) View.VISIBLE else View.GONE
    }

    /** İzin hiç sorulmadıysa sistem penceresi; reddedildiyse ya da kanal kapalıysa ayar sayfası. */
    private fun openNotif() {
        val p = Notif.problem(this)
        if (p == Notif.Problem.APP_OFF && Build.VERSION.SDK_INT >= 33 && !Prefs.notifAsked(this) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Prefs.setNotifAsked(this)
            notifProblem = p
            notifAskAt = System.currentTimeMillis()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            return
        }
        if (!Notif.openSettings(this, p)) {
            Toast.makeText(this, "Ayar sayfası açılamadı: Ayarlar > Uygulamalar > Tessa Phone > Bildirimler", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildMissedCard() {
        missedTitle = label("", 17f, true)
        missedList = LinearLayout(this)
        missedList.orientation = LinearLayout.VERTICAL
        missedCard = card(
            missedTitle,
            label("Dokununca açılır.", 12f, false, cSub),
            missedList,
            button("Tamam") {
                Prefs.clearMissed(this)
                refreshMissed()
            }
        )
        missedCard.visibility = View.GONE
    }

    /** Kaçırılan dosyalar listesi değiştiyse kartı yeniden çizer (uygulama açıkken gelenler de görünür). */
    private fun refreshMissed() {
        if (!::missedCard.isInitialized) return
        val raw = Prefs.missedRaw(this)
        if (raw == missedShown) return
        missedShown = raw
        val items = Prefs.missed(this)
        missedCard.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        missedList.removeAllViews()
        if (items.isEmpty()) return
        missedTitle.text = "Sen yokken " + items.size + " dosya geldi"
        val recent = items.reversed() // en yeni üstte
        for (m in recent.take(5)) {
            val t = label(m.name, 14f, false, cAccent)
            t.maxLines = 1
            t.ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            t.setPadding(dp(12), dp(10), dp(12), dp(10))
            t.background = ripple(cField, 12)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(6)
            t.layoutParams = lp
            t.setOnClickListener { openMissed(m) }
            missedList.addView(t)
        }
        if (recent.size > 5) {
            missedList.addView(label("ve " + (recent.size - 5) + " dosya daha", 12f, false, cSub).also {
                it.setPadding(0, dp(6), 0, 0)
            })
        }
    }

    private fun openMissed(m: Prefs.Missed) {
        val uri = Uri.parse(m.uri)
        val exists = try {
            contentResolver.openFileDescriptor(uri, "r")?.close()
            true
        } catch (e: Exception) {
            false
        }
        if (!exists) {
            toast("Dosya bulunamadı (silinmiş olabilir)")
            return
        }
        val view = Intent(Intent.ACTION_VIEW)
        view.setDataAndType(uri, m.mime.ifEmpty { "*/*" })
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (e: Exception) {
            toast("Bu dosyayı açacak uygulama yok")
        }
    }

    private fun buildBgCard() {
        bgBattery = label("", 13f, false, cSub)
        bgBatteryBtn = button("İzin ver", true) { Background.requestIgnore(this) }
        bgRestrict = label(
            "Pil kullanımı 'Kısıtlı' seçili: bu durumda Tessa arka planda hiç çalışamaz. " +
                "Açılan sayfada Pil > 'Kısıtlamasız' (ya da 'Optimize edilmiş') seç.",
            13f, false, cYellow
        )
        bgRestrictBtn = button("Uygulama bilgisini aç") { Background.openAppInfo(this) }

        bgOemBox = LinearLayout(this)
        bgOemBox.orientation = LinearLayout.VERTICAL
        val oem = Background.oem()
        bgOemState = label("", 14f, true)
        bgOemDoneBtn = button("Yaptım", true) {
            Prefs.setOemDone(this, true)
            refreshBg()
        }
        if (oem != null) {
            bgOemState.setPadding(0, dp(12), 0, dp(2))
            bgOemBox.addView(bgOemState)
            bgOemBox.addView(label(oem.text, 13f, false, cSub))
            for (b in oem.buttons) {
                bgOemBox.addView(button(b.label) {
                    if (!Background.open(this, b.intents(this))) {
                        Toast.makeText(this, "Ayar sayfası açılamadı, telefonun Ayarlar > Uygulamalar > Tessa Phone bölümüne bak", Toast.LENGTH_LONG).show()
                    }
                })
            }
            bgOemBox.addView(bgOemDoneBtn)
        }
        bgOemBox.visibility = if (oem != null) View.VISIBLE else View.GONE

        bgAllOk = label("Her şey tamam: Tessa arka planda açık kalabilir.", 13f, false, cGreen)
        bgHideBtn = button("Gizle") {
            bgForce = false
            refreshBg()
        }

        bgCard = card(
            label("Arka planda çalışma", 17f, true),
            label(
                "PC'den gelen dosyaları alabilmek için Tessa'nın arka planda açık kalması gerekir. " +
                    "Bazı telefonlar pil tasarrufu için uygulamayı kapatır.",
                13f, false, cSub
            ),
            label("1) Pil kısıtlaması", 14f, true).also { it.setPadding(0, dp(12), 0, dp(2)) },
            bgBattery,
            bgBatteryBtn,
            bgRestrict,
            bgRestrictBtn,
            bgOemBox,
            bgAllOk,
            bgHideBtn
        )
        refreshBg()
    }

    private fun refreshBg() {
        if (!::bgCard.isInitialized) return
        val ign = Background.ignoring(this)
        val res = Background.restricted(this)
        val oem = Background.oem()
        val oemOk = Background.oemOk(this)
        val all = ign && !res && oemOk

        bgBattery.text = if (ign) "Tamam: pil optimizasyonu Tessa için kapalı."
        else "Açılan pencerede 'İzin ver'e bas."
        bgBattery.setTextColor(if (ign) cGreen else cSub)
        bgBatteryBtn.visibility = if (ign) View.GONE else View.VISIBLE
        bgRestrict.visibility = if (res) View.VISIBLE else View.GONE
        bgRestrictBtn.visibility = if (res) View.VISIBLE else View.GONE
        if (oem != null) {
            bgOemState.text = "2) " + oem.name + " ayarı" + when {
                Prefs.oemDone(this) -> " (yaptın)"
                oemOk -> " (tamam)"
                else -> ""
            }
            bgOemDoneBtn.visibility = if (oemOk) View.GONE else View.VISIBLE
        }
        bgAllOk.visibility = if (all) View.VISIBLE else View.GONE
        bgHideBtn.visibility = if (all) View.VISIBLE else View.GONE
        bgCard.visibility = if (!all || bgForce) View.VISIBLE else View.GONE
    }

    /** Ayarlar'daki "Arka planda çalışma" butonu: kartı gösterir ve üstüne kaydırır. */
    private fun showBgCard() {
        bgForce = true // her şey tamam olsa da göster; üretici sayfası butonları her zaman kartta durur
        refreshBg()
        scroll.post { scroll.smoothScrollTo(0, bgCard.top) }
    }

    /** İlk açılışta (mevcut kullanıcılar dahil) bir kez sorar. "Sonra" denirse pencere bir daha çıkmaz, kart üstte kalır. */
    private fun askBackgroundOnce() {
        if (isFinishing) return
        if (Prefs.bgAsked(this) || Background.allDone(this)) {
            Prefs.setBgAsked(this)
            focusPairing() // pencere yok: doğrudan eşleştirmeye
            return
        }
        Prefs.setBgAsked(this)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Arka planda çalışma")
            .setMessage(
                "Tessa'nın PC'den gelen dosyaları alabilmesi için arka planda açık kalması gerekiyor. " +
                    "Bazı telefonlar pil tasarrufu için uygulamayı kapatıyor.\n\nŞimdi ayarlayalım mı? 1-2 dakika sürer."
            )
            .setPositiveButton("Ayarla") { _, _ ->
                pairNext = true // ayarlar bitince (onResume) eşleştirme kartına geçilir
                showTab(2)
                refreshBg()
                scroll.post { scroll.smoothScrollTo(0, bgCard.top) }
                if (!Background.ignoring(this)) Background.requestIgnore(this)
            }
            .setNegativeButton("Sonra") { _, _ -> focusPairing() }
            .setOnCancelListener { focusPairing() }
            .show()
    }

    /** Eşleşmemişse Ayarlar'da eşleştirme kartına kaydırır, kod kutusunu seçer ve klavyeyi açar. */
    private fun focusPairing() {
        pairNext = false
        if (isFinishing || Prefs.token(this).isNotEmpty() || !::pairCard.isInitialized) return
        showTab(2)
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            scroll.smoothScrollTo(0, pairCard.top)
            codeInput.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(codeInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }, 350)
    }

    // ---------------- Yaşam döngüsü ----------------
    override fun onResume() {
        super.onResume()
        refreshBg() // ayarlardan dönünce kartı güncelle
        refreshNotif() // bildirimler açıldıysa kırmızı kart/alt yazı kaybolur
        refreshMissed()
        refreshTile()
        refreshShots() // izin ayarlardan değiştirildiyse
        existsCache.clear() // başka uygulamada silinen dosyalar "silindi" görünsün
        recentShown = -1
        if (tab == 1 || wide) refreshHistory(true)
        refreshWarn()
        if (pairNext && Background.allDone(this)) focusPairing() // arka plan ayarları bitti: sıradaki adım eşleştirme
        handler.post(refresh)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshNotif()
        if (requestCode == 1) handler.post { askBackgroundOnce() }
        if (requestCode == 2) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            // Sistem pencereyi hiç göstermeden reddettiyse (daha önce kalıcı reddedilmiş) ayar sayfasına geç
            if (!granted && System.currentTimeMillis() - notifAskAt < 600) Notif.openSettings(this, notifProblem)
        }
        if (requestCode == 3) {
            val acc = Shots.access(this)
            if (acc == Shots.Access.NONE && System.currentTimeMillis() - shotAskAt < 600) {
                // Pencere hiç açılmadı (kalıcı reddedilmiş): izni uygulama bilgisinden açsın
                Toast.makeText(this, "Uygulama bilgisi > İzinler > Fotoğraflar ve videolar > Tümüne izin ver", Toast.LENGTH_LONG).show()
                Background.openAppInfo(this)
            }
            refreshShots()
            refreshWarn()
            if (pendingLastShot) {
                pendingLastShot = false
                if (acc == Shots.Access.FULL) sendLastShot()
                else if (acc == Shots.Access.PARTIAL) partialShotDialog()
            }
        }
    }

    private fun update() {
        val paired = Prefs.token(this).isNotEmpty()
        val on = paired && State.online
        val pc = Prefs.pcName(this)
        val net = State.net
        when {
            !paired -> {
                statusView.text = "Eşleşmedi"
                statusSub.text = "Ayarlar'dan PC ile eşleştir"
            }
            on -> {
                statusView.text = "Bağlı: " + pc + (if (net.isNotEmpty()) " · $net" else "")
                statusSub.text = "PC'ye gönderebilir, PC'den alabilirsin"
            }
            else -> {
                statusView.text = if (State.running) "Bağlı değil" else "Kapalı"
                statusSub.text = if (State.running) State.status else "Açmak için: Ayarlar > Bağlantıyı yeniden başlat"
            }
        }
        dotView.background = shape(if (on) cGreen else cYellow, 6)

        val sb = StringBuilder()
        if (!paired) sb.append("Eşleşme yok.")
        else {
            sb.append("PC: ").append(pc)
            val host = Prefs.host(this)
            if (host.isNotEmpty()) sb.append("\nAdres: ").append(host)
            if (net.isNotEmpty()) sb.append("\nAğ: ").append(net)
            sb.append("\nDurum: ").append(State.status)
            if (Prefs.pin(this).length >= 16) sb.append("\nGüvenlik parmak izi: ").append(Prefs.pin(this).take(16).chunked(4).joinToString(" "))
        }
        detailText.text = sb.toString()

        refreshMissed() // uygulama açıkken gelenler de hemen görünsün (değişmediyse bir şey yapmaz)
        refreshRecent()
        if (tab == 1 || wide) refreshHistory(false)
        if (++ticks % 4 == 0) refreshWarn()

        // Aktarım kartı: küçük aktarımlar bitince birkaç saniye sonra kaybolur
        var xs = Xfer.state
        if (xs == 2 && !Xfer.notif && System.currentTimeMillis() - Xfer.endMs > 4000) {
            Xfer.clear(this)
            xs = 0
        }
        txCard.visibility = if (xs == 0) View.GONE else View.VISIBLE
        if (xs != 0) {
            txTitle.text = Xfer.title()
            txName.text = Xfer.name
            txBar.progress = if (xs == 2) 1000 else (Xfer.fraction() * 1000).toInt()
            txInfo.text = if (xs == 1) Xfer.info() else ""
            txInfo.visibility = if (xs == 1) View.VISIBLE else View.GONE
            txClose.visibility = if (xs == 1) View.GONE else View.VISIBLE
            txCancel.visibility = if (xs == 1) View.VISIBLE else View.GONE
        }
    }

    // ---------------- Eylemler ----------------
    private fun requirePaired(): Boolean {
        if (Prefs.token(this).isNotEmpty()) return true
        toast("Önce PC ile eşleştir (Ayarlar)")
        focusPairing()
        return false
    }

    private fun pickFiles() {
        if (!requirePaired()) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 77)
        } catch (e: Exception) {
            toast("Dosya seçici açılamadı")
        }
    }

    /** Sistemin fotoğraf seçicisi (izin istemez). */
    private fun pickMedia() {
        if (!requirePaired()) return
        val i = if (Build.VERSION.SDK_INT >= 33) {
            Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit())
        } else {
            Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, 79)
        } catch (e: Exception) {
            toast("Fotoğraf seçici açılamadı")
        }
    }

    private fun sendLastShot() {
        if (!requirePaired()) return
        when (Shots.access(this)) {
            Shots.Access.FULL -> {
                val app = applicationContext
                Thread {
                    val s = Shots.latest(app)
                    runOnUiThread {
                        if (s == null) toast("Ekran görüntüsü bulunamadı")
                        else ShareActivity.copyAndSend(this, listOf(s.uri), null, false, false)
                    }
                }.start()
            }
            Shots.Access.PARTIAL -> partialShotDialog()
            Shots.Access.NONE -> {
                pendingLastShot = true
                requestShotPerm()
            }
        }
    }

    private fun partialShotDialog() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Tam erişim gerekiyor")
            .setMessage("'Sadece seçili fotoğraflar' izniyle en son ekran görüntüsü görünmez. İzni değiştir'e bas ve 'Tümüne izin ver'i seç.")
            .setPositiveButton("İzni değiştir") { _, _ ->
                pendingLastShot = true
                requestShotPerm()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun clipboardText(): String {
        return try {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /** Metin kutusu (panodaki metinle dolu); Gönder'e basınca PC'nin panosuna gider. */
    private fun askSendText() {
        if (!requirePaired()) return
        val e = EditText(this)
        e.setText(clipboardText())
        e.setSelection(e.text.length)
        e.minLines = 4
        e.maxLines = 10
        e.gravity = Gravity.TOP or Gravity.START
        e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        e.hint = "PC'ye gönderilecek metin"
        val box = FrameLayout(this)
        box.setPadding(dp(20), dp(8), dp(20), 0)
        box.addView(e)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("PC'ye metin gönder")
            .setView(box)
            .setPositiveButton("Gönder") { _, _ ->
                val t = e.text.toString()
                if (t.isBlank()) toast("Metin boş") else Sender.sendText(this, t)
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun closeApp() {
        // Bildirimdeki "Uygulamayı kapat" ile aynı yol: döngü, bağlantı, WifiLock, aktarım ve bildirimler kapanır
        Prefs.setClosed(this, true)
        try {
            startService(Intent(this, BridgeService::class.java).setAction(BridgeService.ACTION_STOP))
        } catch (e: Exception) {
            try {
                stopService(Intent(this, BridgeService::class.java))
            } catch (x: Exception) {
            }
        }
        finishAndRemoveTask()
    }

    private fun toastUi(m: String) {
        runOnUiThread { Toast.makeText(this, m, Toast.LENGTH_LONG).show() }
    }

    private fun checkUpdate(manual: Boolean) {
        val app = applicationContext
        Thread {
            val info = try {
                Updater.latest()
            } catch (e: Exception) {
                // Gerçek sebebi göster (HTTP kodu, istek sınırı, bağlantı hatası)
                if (manual) toastUi("Güncelleme denetlenemedi: " + (e.message ?: e.toString()))
                return@Thread
            }
            if (info == null) {
                if (manual) toastUi("Güncelleme denetlenemedi: en yeni sürümde APK bulunamadı")
                return@Thread
            }
            if (info.code <= Updater.installed(app)) {
                if (manual) toastUi("Güncelsin (sürüm " + Updater.installed(app) + ")")
                return@Thread
            }
            toastUi("Yeni sürüm " + info.code + " indiriliyor...")
            try {
                val f = Updater.download(app, info)
                runOnUiThread {
                    if (!Updater.install(this, f)) {
                        Toast.makeText(this, "Tessa Phone için 'Bu kaynaktan yüklemeye izin ver'i aç, sonra Güncellemeyi denetle'ye tekrar bas", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                toastUi("İndirilemedi: " + (e.message ?: e.toString()))
            }
        }.start()
    }

    private fun startBridge(restart: Boolean) {
        Prefs.setClosed(this, false) // kullanıcı uygulamayı açtı: artık kendiliğinden başlayabilir
        try {
            if (restart) stopService(Intent(this, BridgeService::class.java))
            startForegroundService(Intent(this, BridgeService::class.java))
        } catch (e: Exception) {
            Toast.makeText(this, "Servis başlatılamadı: " + e.message, Toast.LENGTH_LONG).show()
        }
    }

    private fun doPair() {
        val code = codeInput.text.toString().trim()
        val manual = ipInput.text.toString().trim()
        if (code.length != 6) {
            toast("6 haneli kodu gir")
            return
        }
        statusView.text = "PC aranıyor..."
        toast("PC aranıyor...")
        val app = applicationContext
        Thread {
            val hosts: List<String> = if (manual.isNotEmpty()) listOf(manual) else Net.discover(2500)
            if (hosts.isEmpty()) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "PC bulunamadı. Tessa açık mı? Aynı Wi-Fi mi? Güvenlik duvarına izin verdin mi? IP'yi elle de yazabilirsin.",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@Thread
            }
            var lastErr = "bilinmeyen hata"
            for (h in hosts) {
                try {
                    val fp = Net.captureFingerprint(h) ?: throw java.io.IOException("güvenli bağlantı kurulamadı")
                    val r = Net.pair(h, code, Build.MODEL ?: "Android", fp)
                    Prefs.savePair(app, h, r.first, r.second, fp)
                    Net.pin = fp
                    runOnUiThread {
                        Toast.makeText(this, "Eşleşti: " + r.second, Toast.LENGTH_LONG).show()
                        codeInput.setText("")
                        startBridge(true)
                        refreshWarn()
                        showTab(0)
                    }
                    return@Thread
                } catch (e: Exception) {
                    lastErr = e.message ?: e.toString()
                }
            }
            runOnUiThread { Toast.makeText(this, "Eşleşemedi: $lastErr", Toast.LENGTH_LONG).show() }
        }.start()
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 80) {
            // Silme onayı (sistem penceresi)
            val id = pendingDelete
            pendingDelete = -1L
            if (resultCode == RESULT_OK && id >= 0) {
                val e = History.get(this, id)
                if (e != null) {
                    if (Build.VERSION.SDK_INT < 30) {
                        try {
                            contentResolver.delete(Uri.parse(e.uri), null, null)
                        } catch (x: Exception) {
                        }
                    }
                    removeEntry(e)
                    toast("Dosya silindi")
                }
            }
            return
        }
        if ((requestCode != 77 && requestCode != 79) || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } else if (data.data != null) {
            uris.add(data.data!!)
        }
        if (uris.isEmpty()) return
        // Geçmiş'ten açıp tekrar gönderebilmek için kalıcı okuma izni (seçici destekliyorsa)
        for (u in uris) {
            try {
                contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
        }
        // Office dosyası varsa Paylaş menüsündeki gibi bir kez sor (PDF mi, orijinal mi)
        val office = uris.count { Net.isOffice(ShareActivity.nameOf(this, it)) }
        if (office > 0) PdfAsk.ask(this, office) { pdf -> sendPicked(uris, pdf) }
        else sendPicked(uris, false)
    }

    private fun sendPicked(uris: List<Uri>, pdf: Boolean) = ShareActivity.copyAndSend(this, uris, null, pdf, false)

    /** Android 13+ sistemin "kutucuk eklensin mi?" penceresi var; Huawei/Honor'da çalışmadığı için orada sadece tarif. */
    private fun canAddTile(): Boolean {
        val m = (Build.MANUFACTURER ?: "").lowercase()
        return Build.VERSION.SDK_INT >= 33 && !m.contains("huawei") && !m.contains("honor")
    }

    private fun manualTileText(): String {
        val m = (Build.MANUFACTURER ?: "").lowercase()
        return if (m.contains("huawei") || m.contains("honor"))
            "Eklemek için: bildirim panelini aşağı çek, sağ üstteki kalem (Düzenle) simgesine dokun, " +
                "'Tessa' kutucuğunu basılı tutup yukarıdaki listeye sürükle."
        else
            "Eklemek için: bildirim panelini iki kez aşağı çek, kalem (Düzenle) simgesine dokun, " +
                "'Tessa' kutucuğunu basılı tutup yukarıdaki listeye sürükle."
    }

    private fun refreshTile() {
        if (!::tileText.isInitialized) return
        val intro = "Bildirim panelinden Tessa'yı tek dokunuşla açıp kapat, durumunu gör (Bağlı, Bağlanıyor, Kapalı). " +
            "Uzun basınca uygulama açılır."
        when {
            Prefs.tileAdded(this) -> {
                tileText.text = "Eklendi. $intro"
                tileBtn.visibility = View.GONE
            }
            canAddTile() -> {
                tileText.text = intro
                tileBtn.visibility = View.VISIBLE
            }
            else -> {
                tileText.text = intro + "\n\n" + manualTileText()
                tileBtn.visibility = View.GONE
            }
        }
    }

    private fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val sbm = getSystemService(android.app.StatusBarManager::class.java)
            sbm.requestAddTileService(
                android.content.ComponentName(this, TessaTile::class.java),
                "Tessa",
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_tile),
                mainExecutor
            ) { result: Int ->
                when (result) {
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> {
                        Prefs.setTileAdded(this, true)
                        refreshTile()
                    }
                    android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {} // kullanıcı vazgeçti
                    else -> tileFailed()
                }
            }
        } catch (e: Exception) {
            tileFailed()
        }
    }

    /** Sistem penceresi açılamadı: elle ekleme tarifini göster. */
    private fun tileFailed() {
        tileText.text = manualTileText()
        tileBtn.visibility = View.GONE
    }
}
