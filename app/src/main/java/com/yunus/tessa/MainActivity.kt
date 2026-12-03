package com.yunus.tessa

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Eşleştirme ve durum ekranı. Günlük kullanımda açmana gerek yok: Paylaş menüsü yeter. */
class MainActivity : Activity() {
    private lateinit var statusView: TextView
    private lateinit var codeInput: EditText
    private lateinit var ipInput: EditText
    private val handler = Handler(Looper.getMainLooper())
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
    private lateinit var dotView: View
    private lateinit var txCard: LinearLayout
    private lateinit var txTitle: TextView
    private lateinit var txName: TextView
    private lateinit var txInfo: TextView
    private lateinit var txBar: android.widget.ProgressBar
    private lateinit var txClose: TextView
    private lateinit var txCancel: Button

    // "Arka planda çalışma" kartı
    private lateinit var scroll: ScrollView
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

    // İlk açılış sırası: bildirim izni > arka plan penceresi > eşleştirme kartı
    private lateinit var pairCard: LinearLayout
    private var pairNext = false // "Ayarla" seçildi: arka plan ayarları bitince eşleştirmeye geç

    private fun shape(color: Int, radiusDp: Int): android.graphics.drawable.GradientDrawable {
        val g = android.graphics.drawable.GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radiusDp).toFloat()
        return g
    }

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
        val bgc = if (primary) cAccent else cField
        b.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33FFFFFF), shape(bgc, 16), null
        )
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = cBg
        window.navigationBarColor = cBg

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(28), dp(16), dp(24))

        // Başlık
        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.setPadding(dp(6), 0, dp(6), dp(14))
        head.addView(label("Tessa Phone", 28f, true))
        head.addView(label("Sürüm " + Updater.installed(this), 12f, false, cSub))
        col.addView(head)

        // Durum
        val st = LinearLayout(this)
        st.orientation = LinearLayout.HORIZONTAL
        st.gravity = Gravity.CENTER_VERTICAL
        dotView = View(this)
        dotView.layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).also { it.rightMargin = dp(12) }
        dotView.background = shape(0xFFFFC857.toInt(), 6)
        statusView = label("", 15f)
        statusView.setPadding(0, 0, 0, 0)
        st.addView(dotView)
        st.addView(statusView)
        col.addView(card(st))

        // Bildirimler kapalı uyarısı ve kaçırılan dosyalar: arka plan kartının üstünde
        buildNotifCard()
        col.addView(notifCard)
        buildMissedCard()
        col.addView(missedCard)

        // Arka planda çalışma: gereken ayarlar tamamlanana kadar üstte durur
        buildBgCard()
        col.addView(bgCard)

        // Büyük dosya aktarımı (100 MB ve üstü): başlık + çarpı, ad, çubuk, bilgi, iptal
        val txHead = LinearLayout(this)
        txHead.orientation = LinearLayout.HORIZONTAL
        txHead.gravity = Gravity.CENTER_VERTICAL
        txTitle = label("", 15f, true)
        txTitle.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        txClose = TextView(this)
        txClose.text = "\u2715"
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

        // Eylemler
        col.addView(
            card(
                button("Dosya seç ve PC'ye gönder", true) { pickFiles() },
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

        // Bilgi
        col.addView(
            card(
                label("Nasıl kullanılır", 17f, true),
                label(
                    "Tabletten PC'ye: herhangi bir uygulamada (Notlar, Galeri, Dosyalar...) Paylaş > Tessa.\n\n" +
                        "PC'den tablete: dosyayı adaya bırak ya da ekran görüntüsünü alıp Ctrl+V yap. " +
                        "Görseller Galeri'de 'Tessa' albümüne, diğer dosyalar Dosyalar > İndirilenler > Tessa klasörüne iner.",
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

        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        sv.addView(col)
        scroll = sv
        setContentView(sv)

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

    override fun onResume() {
        super.onResume()
        refreshBg() // ayarlardan dönünce kartı güncelle
        refreshNotif() // bildirimler açıldıysa kırmızı kart/alt yazı kaybolur
        refreshMissed()
        refreshTile()
        if (pairNext && Background.allDone(this)) focusPairing() // arka plan ayarları bitti: sıradaki adım eşleştirme
        handler.post(refresh)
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
        if (!::notifCard.isInitialized) return
        notifProblem = Notif.problem(this)
        notifText.text = when (notifProblem) {
            Notif.Problem.INCOMING_SILENT ->
                "\"Gelen dosyalar\" bildirimi sessize alınmış. PC'den dosya geldiğinde fark etmeyebilirsin."
            Notif.Problem.BRIDGE_OFF ->
                "\"Bağlantı\" bildirimi kapalı. Bildirimdeki Dosya gönder butonu görünmez."
            else ->
                "Bildirimler kapalı. PC'den dosya geldiğinde haber veremem ve bildirimdeki Dosya gönder butonu görünmez."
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
            t.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), shape(cField, 12), null
            )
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
            Toast.makeText(this, "Dosya bulunamadı (silinmiş olabilir)", Toast.LENGTH_SHORT).show()
            return
        }
        val view = Intent(Intent.ACTION_VIEW)
        view.setDataAndType(uri, m.mime.ifEmpty { "*/*" })
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(view)
        } catch (e: Exception) {
            Toast.makeText(this, "Bu dosyayı açacak uygulama yok", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildBgCard() {
        bgBattery = label("", 13f, false, cSub)
        bgBatteryBtn = button("İzin ver", true) { Background.requestIgnore(this) }
        bgRestrict = label(
            "Pil kullanımı 'Kısıtlı' seçili: bu durumda Tessa arka planda hiç çalışamaz. " +
                "Açılan sayfada Pil > 'Kısıtlamasız' (ya da 'Optimize edilmiş') seç.",
            13f, false, 0xFFFFC857.toInt()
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

        bgAllOk = label("Her şey tamam: Tessa arka planda açık kalabilir.", 13f, false, 0xFF7BE0A4.toInt())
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
        bgBattery.setTextColor(if (ign) 0xFF7BE0A4.toInt() else cSub)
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

    /** Ana ekrandaki "Arka planda çalışma" butonu: kartı gösterir ve üstüne kaydırır. */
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
        android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Arka planda çalışma")
            .setMessage(
                "Tessa'nın PC'den gelen dosyaları alabilmesi için arka planda açık kalması gerekiyor. " +
                    "Bazı telefonlar pil tasarrufu için uygulamayı kapatıyor.\n\nŞimdi ayarlayalım mı? 1-2 dakika sürer."
            )
            .setPositiveButton("Ayarla") { _, _ ->
                pairNext = true // ayarlar bitince (onResume) eşleştirme kartına geçilir
                refreshBg()
                scroll.post { scroll.smoothScrollTo(0, bgCard.top) }
                if (!Background.ignoring(this)) Background.requestIgnore(this)
            }
            .setNegativeButton("Sonra") { _, _ -> focusPairing() }
            .setOnCancelListener { focusPairing() }
            .show()
    }

    /** Eşleşmemişse eşleştirme kartına kaydırır, kod kutusunu seçer ve klavyeyi açar. */
    private fun focusPairing() {
        pairNext = false
        if (isFinishing || Prefs.token(this).isNotEmpty() || !::pairCard.isInitialized) return
        handler.postDelayed({
            if (isFinishing) return@postDelayed
            scroll.smoothScrollTo(0, pairCard.top)
            codeInput.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(codeInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }, 350)
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        super.onPause()
    }

    private fun update() {
        val paired = Prefs.token(this).isNotEmpty()
        statusView.text = if (!paired) "Eşleşmedi" else State.status +
            (if (Prefs.pin(this).length >= 16) "\nGüvenlik parmak izi: " + Prefs.pin(this).take(16).chunked(4).joinToString(" ") else "")
        val on = paired && State.online
        dotView.background = shape(if (on) 0xFF7BE0A4.toInt() else 0xFFFFC857.toInt(), 6)

        refreshMissed() // uygulama açıkken gelenler de hemen görünsün (değişmediyse bir şey yapmaz)

        val xs = Xfer.state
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
            Toast.makeText(this, "6 haneli kodu gir", Toast.LENGTH_SHORT).show()
            return
        }
        statusView.text = "PC aranıyor..."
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
                    }
                    return@Thread
                } catch (e: Exception) {
                    lastErr = e.message ?: e.toString()
                }
            }
            runOnUiThread { Toast.makeText(this, "Eşleşemedi: $lastErr", Toast.LENGTH_LONG).show() }
        }.start()
    }

    private fun pickFiles() {
        if (Prefs.token(this).isEmpty()) {
            Toast.makeText(this, "Önce eşleştir", Toast.LENGTH_SHORT).show()
            return
        }
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        @Suppress("DEPRECATION")
        startActivityForResult(i, 77)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 77 || resultCode != RESULT_OK || data == null) return
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } else if (data.data != null) {
            uris.add(data.data!!)
        }
        if (uris.isEmpty()) return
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
