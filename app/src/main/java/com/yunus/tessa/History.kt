package com.yunus.tessa

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Gelen ve giden dosya/metin geçmişi. Uygulamanın kendi klasöründe (history.json) durur, en fazla 500 kayıt.
 * Dosyaların kendisi burada tutulmaz: sadece adı, türü, boyutu ve adresi (uri). Metinlerin kendisi tutulur (kopyalamak için).
 */
object History {
    const val MAX = 500

    class Entry(
        val id: Long,
        val time: Long,
        val incoming: Boolean,
        val name: String,
        val mime: String,
        val size: Long,
        val uri: String?,
        val text: String?,
        /** Dönüştürmenin sonucu (telefonda ya da PC'de). */
        val conv: Boolean = false
    ) {
        val isText: Boolean get() = text != null
        val isMedia: Boolean get() = text == null && (mime.startsWith("image/") || mime.startsWith("video/"))
    }

    /** Her değişiklikte artar: ekran listeyi yeniden çizer. */
    @Volatile var version = 0
    private val lock = Any()
    private var cache: ArrayList<Entry>? = null
    private var lastId = 0L

    private fun file(c: Context) = File(c.filesDir, "history.json")

    private fun load(c: Context): ArrayList<Entry> {
        cache?.let { return it }
        val out = ArrayList<Entry>()
        try {
            val f = file(c)
            if (f.exists()) {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    out.add(
                        Entry(
                            o.getLong("id"), o.optLong("t"), o.optBoolean("in"), o.optString("n"), o.optString("m"),
                            o.optLong("s", -1),
                            if (o.has("u") && !o.isNull("u")) o.getString("u") else null,
                            if (o.has("x") && !o.isNull("x")) o.getString("x") else null,
                            o.optBoolean("c", false)
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        cache = out
        return out
    }

    private fun save(c: Context, list: List<Entry>) {
        val a = JSONArray()
        for (e in list) {
            val o = JSONObject().put("id", e.id).put("t", e.time).put("in", e.incoming).put("n", e.name).put("m", e.mime).put("s", e.size)
            if (e.uri != null) o.put("u", e.uri)
            if (e.text != null) o.put("x", e.text)
            if (e.conv) o.put("c", true)
            a.put(o)
        }
        try {
            val tmp = File(c.filesDir, "history.json.tmp")
            tmp.writeText(a.toString())
            if (!tmp.renameTo(file(c))) {
                file(c).writeText(a.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
        }
        version++
    }

    /** Kayıt ekler, kaydın numarasını döner. */
    fun add(ctx: Context, incoming: Boolean, name: String, mime: String, size: Long, uri: String?, text: String? = null, conv: Boolean = false): Long {
        val c = ctx.applicationContext
        synchronized(lock) {
            val list = load(c)
            var id = System.currentTimeMillis()
            if (id <= lastId) id = lastId + 1
            lastId = id
            list.add(Entry(id, System.currentTimeMillis(), incoming, name, mime, size, uri, text, conv))
            while (list.size > MAX) list.removeAt(0)
            save(c, list)
            return id
        }
    }

    /** Eskiden yeniye. */
    fun all(ctx: Context): List<Entry> = synchronized(lock) { ArrayList(load(ctx.applicationContext)) }

    fun get(ctx: Context, id: Long): Entry? = synchronized(lock) { load(ctx.applicationContext).firstOrNull { it.id == id } }

    fun remove(ctx: Context, id: Long) {
        val c = ctx.applicationContext
        synchronized(lock) {
            val l = load(c)
            if (l.removeAll { it.id == id }) save(c, l)
        }
    }

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Dosya hâlâ duruyor ve okunabiliyor mu (silindiyse ya da erişim kalmadıysa false). Arka planda çağır. */
    fun exists(ctx: Context, uri: String?): Boolean {
        if (uri == null) return false
        return try {
            ctx.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.close()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun fmtSize(b: Long): String = when {
        b < 0 -> ""
        b < 1024 -> "$b B"
        b < 1048576L -> String.format(Locale.US, "%d KB", b / 1024)
        b < 1073741824L -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
        else -> String.format(Locale.US, "%.1f GB", b / 1073741824.0)
    }
}
