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
import android.os.PowerManager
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
    private lateinit var dotView: View
    private lateinit var txCard: LinearLayout
    private lateinit var txTitle: TextView
    private lateinit var txName: TextView
    private lateinit var txInfo: TextView
    private lateinit var txBar: android.widget.ProgressBar
    private lateinit var txClose: TextView
    private lateinit var txCancel: Button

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
        col.addView(
            card(
                label("Eşleştirme", 17f, true),
                label("PC'de Tessa Win'i aç, adaya tıkla, Ayarlar sekmesindeki 6 haneli kodu buraya yaz.", 13f, false, cSub),
                codeInput,
                ipInput,
                button("Eşleştir", true) { doPair() }
            )
        )

        // Eylemler
        col.addView(
            card(
                button("Dosya seç ve PC'ye gönder", true) { pickFiles() },
                button("Pil kısıtlamasını kaldır (önemli)") { batteryExemption() },
                button("Bağlantıyı yeniden başlat") { startBridge(true) },
                button("Güncellemeyi denetle") { checkUpdate(true) },
                button("Uygulamayı kapat") { closeApp() }
            )
        )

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

        val sv = ScrollView(this)
        sv.setBackgroundColor(cBg)
        sv.addView(col)
        setContentView(sv)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Net.pin = Prefs.pin(this)
        if (Prefs.token(this).isNotEmpty()) startBridge(false)
        checkUpdate(false)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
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
                    val r = Net.pair(h, code, Build.MODEL ?: "Tablet", fp)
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

    private fun batteryExemption() {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "Zaten kaldırılmış", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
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
}
