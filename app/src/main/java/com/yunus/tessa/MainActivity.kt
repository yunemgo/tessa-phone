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
            handler.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        t.setPadding(0, dp(6), 0, dp(6))
        return t
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setOnClickListener { onClick() }
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(20), dp(24), dp(20), dp(24))

        col.addView(label("Tessa Phone", 28f, true))
        col.addView(label("Sürüm " + Updater.installed(this), 13f))
        statusView = label("", 16f)
        col.addView(statusView)

        col.addView(label("Eşleştirme", 18f, true))
        col.addView(label("PC'de Tessa'yı aç, adaya tıkla, Ayarlar sekmesindeki 6 haneli kodu buraya yaz.", 14f))

        codeInput = EditText(this)
        codeInput.hint = "Eşleşme kodu"
        codeInput.inputType = InputType.TYPE_CLASS_NUMBER
        codeInput.gravity = Gravity.CENTER
        codeInput.textSize = 24f
        col.addView(codeInput)

        ipInput = EditText(this)
        ipInput.hint = "PC IP adresi (boş bırak, kendisi bulur)"
        ipInput.inputType = InputType.TYPE_CLASS_PHONE
        col.addView(ipInput)

        col.addView(button("Eşleştir") { doPair() })
        col.addView(label("", 6f))
        col.addView(button("Dosya seç ve PC'ye gönder") { pickFiles() })
        col.addView(button("Pil kısıtlamasını kaldır (önemli)") { batteryExemption() })
        col.addView(button("Bağlantıyı yeniden başlat") { startBridge(true) })
        col.addView(button("Güncellemeyi denetle") { checkUpdate(true) })

        col.addView(label("Nasıl kullanılır", 18f, true))
        col.addView(
            label(
                "Tabletten PC'ye: herhangi bir uygulamada (Huawei Notlar, Galeri, Dosyalar...) Paylaş > Tessa.\n\n" +
                    "PC'den tablete: dosyayı adaya bırak, ya da ekran görüntüsünü alıp Ctrl+V yap. " +
                    "Görseller Galeri'de 'Tessa' albümüne, diğer dosyalar Dosyalar > İndirilenler > Tessa klasörüne iner.",
                14f
            )
        )

        val sv = ScrollView(this)
        sv.addView(col)
        setContentView(sv)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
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
        statusView.text = if (!paired) "Eşleşmedi" else State.status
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
                null
            }
            if (info == null) {
                if (manual) toastUi("Güncelleme denetlenemedi (internet var mı?)")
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
                    val r = Net.pair(h, code, Build.MODEL ?: "Tablet")
                    Prefs.savePair(app, h, r.first, r.second)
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
        Toast.makeText(this, "PC'ye gönderiliyor...", Toast.LENGTH_SHORT).show()
        val app = applicationContext
        Thread {
            val files = ShareActivity.copyUris(app, uris)
            if (files.isNotEmpty()) Sender.sendFiles(app, files)
        }.start()
    }
}
