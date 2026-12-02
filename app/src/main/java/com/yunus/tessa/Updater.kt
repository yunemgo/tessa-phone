package com.yunus.tessa

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * GitHub Releases'teki en yeni APK'yı bulup indirir ve kurulum ekranını açar.
 * Hatalar gerçek sebebiyle (HTTP kodu, GitHub istek sınırı, eksik indirme) IOException olarak döner.
 */
object Updater {
    private const val REPO = "yunemgo/tessa-phone"

    class Info(val code: Int, val url: String, val size: Long)

    fun installed(ctx: Context): Int =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    /** En yeni sürüm; sürümde APK yoksa null. Bağlantı/HTTP hatasında açıklamalı IOException. */
    fun latest(): Info? {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 15000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Tessa-Phone")
        try {
            val rc = try {
                c.responseCode
            } catch (e: Exception) {
                throw IOException("GitHub'a bağlanılamadı (internet var mı?): " + (e.message ?: e.javaClass.simpleName))
            }
            if (rc != 200) {
                if ((rc == 403 || rc == 429) && c.getHeaderField("x-ratelimit-remaining") == "0") {
                    val reset = c.getHeaderField("x-ratelimit-reset")?.toLongOrNull()
                    val at = if (reset != null) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(reset * 1000)) else "bir saat"
                    throw IOException("GitHub istek sınırı doldu (HTTP $rc), $at sonrası tekrar dene")
                }
                throw IOException("GitHub yanıtı HTTP $rc")
            }
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val code = j.getString("tag_name").filter { it.isDigit() }.toIntOrNull() ?: return null
            val assets = j.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) return Info(code, a.getString("browser_download_url"), a.optLong("size", 0L))
            }
            return null
        } finally {
            c.disconnect()
        }
    }

    /** APK'yı önce .part dosyasına indirir, boyutu GitHub'dakiyle karşılaştırır; eksik APK kurulmaya gönderilmez. */
    fun download(ctx: Context, info: Info): File {
        val dir = File(ctx.cacheDir, "update")
        dir.mkdirs()
        val f = File(dir, "tessa.apk")
        val part = File(dir, "tessa.apk.part")
        part.delete()
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 60000 // okuma başına: 60 sn hiç veri gelmezse "durdu" say (toplam süre sınırı yok)
        c.setRequestProperty("User-Agent", "Tessa-Phone")
        try {
            val rc = try {
                c.responseCode
            } catch (e: Exception) {
                throw IOException("İndirme sunucusuna bağlanılamadı: " + (e.message ?: e.javaClass.simpleName))
            }
            if (rc != 200) throw IOException("İndirme HTTP $rc")
            try {
                c.inputStream.use { input -> part.outputStream().use { out -> input.copyTo(out, 65536) } }
            } catch (e: Exception) {
                throw IOException("İndirme kesildi (" + part.length() / 1024 + " KB indi): " + (e.message ?: e.javaClass.simpleName))
            }
        } finally {
            c.disconnect()
        }
        if (info.size > 0 && part.length() != info.size) {
            val got = part.length()
            part.delete()
            throw IOException("Eksik indi: $got / ${info.size} bayt, tekrar dene")
        }
        f.delete()
        if (!part.renameTo(f)) throw IOException("İndirilen dosya kaydedilemedi")
        return f
    }

    /** İzin yoksa izin ekranını açar (false döner); varsa kurulum ekranını açar (true). */
    fun install(ctx: Context, f: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(uri, "application/vnd.android.package-archive")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return true
    }
}
