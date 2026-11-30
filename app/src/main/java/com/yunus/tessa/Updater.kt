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

/** GitHub Releases'teki en yeni APK'yı bulup indirir ve kurulum ekranını açar. */
object Updater {
    private const val REPO = "yunemgo/tessa-phone"

    class Info(val code: Int, val url: String)

    fun installed(ctx: Context): Int =
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    fun latest(): Info? {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Tessa-Phone")
        try {
            if (c.responseCode != 200) return null
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val code = j.getString("tag_name").filter { it.isDigit() }.toIntOrNull() ?: return null
            val assets = j.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) return Info(code, a.getString("browser_download_url"))
            }
            return null
        } finally {
            c.disconnect()
        }
    }

    fun download(ctx: Context, info: Info): File {
        val dir = File(ctx.cacheDir, "update")
        dir.mkdirs()
        val f = File(dir, "tessa.apk")
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 30000
        try {
            if (c.responseCode != 200) throw IOException("HTTP " + c.responseCode)
            c.inputStream.use { input -> f.outputStream().use { out -> input.copyTo(out, 65536) } }
        } finally {
            c.disconnect()
        }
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
