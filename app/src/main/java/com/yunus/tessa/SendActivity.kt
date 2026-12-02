package com.yunus.tessa

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * Kalıcı bildirimdeki "Dosya gönder" butonu: dosya seçtirir ve eşleşmiş PC'ye yollar.
 * Bildirimden PendingIntent.getActivity ile doğrudan açılır (Android 12+ trampoline kısıtına takılmaz).
 * Ekranda sadece dosya seçici ve gerekirse soru penceresi görünür; gönderim başlayınca kendini kapatır.
 */
class SendActivity : Activity() {

    companion object {
        private const val PICK = 78
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // döndürme vb.: seçici zaten açık

        if (Prefs.token(this).isEmpty()) {
            Toast.makeText(this, "Eşleşmiş PC yok. Önce Tessa'yı açıp PC'deki kodla eşleştir.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (!State.online) {
            // Servis PC'ye bağlı değil: kullanıcı ne olduğunu bilsin, isterse yine de denesin
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("PC çevrimdışı")
                .setMessage("PC'ye şu an bağlı değil. Tessa Win açık mı, telefonla PC aynı Wi-Fi'da mı?\n\nDosya seçip yine de denemek ister misin?")
                .setPositiveButton("Yine de dene") { _, _ -> pick() }
                .setNegativeButton("Vazgeç") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        pick()
    }

    private fun pick() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "*/*"
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, PICK)
        } catch (e: Exception) {
            Toast.makeText(this, "Dosya seçici açılamadı", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK) return
        if (resultCode != RESULT_OK || data == null) {
            finish() // vazgeçildi
            return
        }
        val uris = ArrayList<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        } else if (data.data != null) {
            uris.add(data.data!!)
        }
        if (uris.isEmpty()) {
            finish()
            return
        }
        // Office dosyası varsa diğer gönderme yollarındaki gibi bir kez sor
        val office = uris.count { Net.isOffice(ShareActivity.nameOf(this, it)) }
        if (office > 0) PdfAsk.ask(this, office) { pdf -> ShareActivity.copyAndSend(this, uris, null, pdf, true) }
        else ShareActivity.copyAndSend(this, uris, null, false, true)
    }
}
