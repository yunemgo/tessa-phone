package com.yunus.tessa

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.util.Collections

/** Kalıcı ayarlar: eşleşme anahtarı ve son bilinen PC adresi. */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("tessa", Context.MODE_PRIVATE)
    fun token(c: Context): String = sp(c).getString("token", "") ?: ""
    fun host(c: Context): String = sp(c).getString("host", "") ?: ""
    fun pcName(c: Context): String = sp(c).getString("pc", "PC") ?: "PC"
    /** PC'nin TLS sertifikasının parmak izi (eşleşirken sabitlenir). */
    fun pin(c: Context): String = sp(c).getString("pin", "") ?: ""
    fun savePair(c: Context, host: String, token: String, pc: String, pin: String) {
        sp(c).edit().putString("host", host).putString("token", token).putString("pc", pc).putString("pin", pin).apply()
    }
    fun setHost(c: Context, host: String) {
        sp(c).edit().putString("host", host).apply()
    }
    /** Kullanıcı "Uygulamayı kapat"a bastı: uygulama açılana kadar servis kendiliğinden başlamaz (açılışta dahil). */
    fun closed(c: Context): Boolean = sp(c).getBoolean("closed", false)
    fun setClosed(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("closed", v).apply()
    }
    /** "Arka planda çalışma" penceresi bir kez gösterildi mi (yeni anahtar; eşleşme ayarlarına dokunmaz). */
    fun bgAsked(c: Context): Boolean = sp(c).getBoolean("bgAsked", false)
    fun setBgAsked(c: Context) {
        sp(c).edit().putBoolean("bgAsked", true).apply()
    }
    /** Kullanıcı üreticinin (Samsung/Huawei/Xiaomi) ayarını yaptığını onayladı. Programla okunamadığı için elle işaretlenir. */
    fun oemDone(c: Context): Boolean = sp(c).getBoolean("oemDone", false)
    fun setOemDone(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("oemDone", v).apply()
    }
    /** Bildirim izni penceresi bir kez gösterildi: bir daha kendiliğinden açılmaz (sadece butonla). */
    fun notifAsked(c: Context): Boolean = sp(c).getBoolean("notifAsked", false)
    fun setNotifAsked(c: Context) {
        sp(c).edit().putBoolean("notifAsked", true).apply()
    }
    /** Kullanıcı "Bildirimsiz kullan" dedi: kırmızı kart bir daha çıkmaz, altta küçük yazı kalır. */
    fun notifSkip(c: Context): Boolean = sp(c).getBoolean("notifSkip", false)
    fun setNotifSkip(c: Context) {
        sp(c).edit().putBoolean("notifSkip", true).apply()
    }

    /** Hızlı ayar kutucuğu panele eklendi mi (TessaTile.onTileAdded/onTileRemoved yazar). */
    fun tileAdded(c: Context): Boolean = sp(c).getBoolean("tileAdded", false)
    fun setTileAdded(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("tileAdded", v).apply()
    }

    /** Bildirim gösterilemezken gelen dosyalar ("Sen yokken X dosya geldi"). */
    class Missed(val name: String, val mime: String, val uri: String)
    private val missedLock = Any()
    fun missedRaw(c: Context): String = sp(c).getString("missed", "") ?: ""
    fun missed(c: Context): List<Missed> {
        val out = ArrayList<Missed>()
        try {
            val a = org.json.JSONArray(missedRaw(c).ifEmpty { "[]" })
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Missed(o.optString("n"), o.optString("m"), o.optString("u")))
            }
        } catch (e: Exception) {
        }
        return out
    }
    fun addMissed(c: Context, name: String, mime: String, uri: String) {
        synchronized(missedLock) {
            val a = try {
                org.json.JSONArray(missedRaw(c).ifEmpty { "[]" })
            } catch (e: Exception) {
                org.json.JSONArray()
            }
            a.put(org.json.JSONObject().put("n", name).put("m", mime).put("u", uri))
            while (a.length() > 50) a.remove(0)
            sp(c).edit().putString("missed", a.toString()).apply()
        }
    }
    fun clearMissed(c: Context) {
        synchronized(missedLock) { sp(c).edit().remove("missed").apply() }
    }

    /** Ayarlar > "Ekran görüntülerini otomatik gönder". */
    fun autoShot(c: Context): Boolean = sp(c).getBoolean("autoShot", false)
    fun setAutoShot(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("autoShot", v).apply()
    }
    /** Otomatik gönderilen son ekran görüntüsünün numarası (aynısı iki kez gitmesin). */
    fun lastShot(c: Context): Long = sp(c).getLong("lastShot", -1L)
    fun setLastShot(c: Context, id: Long) {
        sp(c).edit().putLong("lastShot", id).apply()
    }

    fun clear(c: Context) {
        val tile = tileAdded(c) // kutucuk panelde durmaya devam ediyor
        sp(c).edit().clear().putBoolean("tileAdded", tile).apply()
    }
}

/** Ekranda gösterilen anlık durum. */
object State {
    @Volatile var status: String = "Başlamadı"
    @Volatile var online: Boolean = false
    /** Bağlantı servisi şu an çalışıyor mu (hızlı ayar kutucuğu ve Paylaş akışı bakar). */
    @Volatile var running: Boolean = false
    /** Bağlı olunan ağın adı (PC söyler; Android ağ adını konum izni olmadan vermiyor). Bilinmiyorsa boş. */
    @Volatile var net: String = ""
}

/**
 * PC'ye gönderilecek bir dosya: ya önbellekteki kopya ([file]) ya da yer yetmediği için
 * kopyalanmadan doğrudan okunan paylaşılan dosya ([uri]). [size] her zaman bilinir (PC Content-Length ister).
 * [origin]: dosyanın asıl adresi (Geçmiş'te açmak / tekrar göndermek için; erişim kalmadıysa kullanılamaz).
 */
class Outgoing(val name: String, val size: Long, val file: File?, val uri: android.net.Uri?, val origin: android.net.Uri? = null) {
    fun open(ctx: Context): InputStream =
        file?.inputStream()
            ?: ctx.contentResolver.openInputStream(uri!!)
            ?: throw IOException("dosya okunamadı")

    /** Önbellekteki kopyayı siler (doğrudan gönderilen dosyaya dokunmaz). */
    fun cleanup() {
        try {
            file?.delete()
        } catch (e: Exception) {
        }
    }
}

object Net {
    const val HTTP_PORT = 53330
    const val UDP_PORT = 53331

    /** [text]: PC'den gelen metin (Tessa Win v26+). Doluysa dosya indirilmez, metin bildirimi gösterilir.
     *  [conv]: bu dosya cihazın dönüştürme isteğinin sonucu (iş kimliği, Tessa Win v30+); [cn] işteki sonuç sayısı; [err] dönüştürme hatası (dosya yok). */
    class Item(val id: String, val name: String, val mime: String, val size: Long, val text: String? = null,
               val conv: String? = null, val cn: Int = 0, val err: String? = null)
    class AuthException : IOException("eşleşme geçersiz")
    class CancelledException : IOException("iptal edildi")

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Şu an güvenilen PC sertifikasının parmak izi. Boşsa hiçbir sunucuya bağlanılmaz. */
    @Volatile var pin: String = ""

    private fun hex(b: ByteArray): String {
        val sb = StringBuilder()
        for (x in b) sb.append(String.format("%02X", x))
        return sb.toString()
    }

    /** Sertifikayı yalnızca parmak izi eşleşirse kabul eder (sertifika sabitleme). */
    private class PinTrust(private val expected: String, val capture: Boolean) : X509TrustManager {
        @Volatile var seen: String = ""
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (chain.isEmpty()) throw CertificateException("sertifika yok")
            val fp = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
            val sb = StringBuilder()
            for (x in fp) sb.append(String.format("%02X", x))
            seen = sb.toString()
            if (capture) return
            if (expected.isEmpty() || !seen.equals(expected, ignoreCase = true)) {
                throw CertificateException("PC sertifikası değişti")
            }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    private fun factory(tm: PinTrust): SSLSocketFactory {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
        return ctx.socketFactory
    }

    /** Eşleşmeden önce PC'nin sertifika parmak izini okur (henüz kimseye güvenilmez, sadece okur). */
    fun captureFingerprint(host: String): String? {
        val tm = PinTrust("", true)
        return try {
            val c = URL("https://$host:$HTTP_PORT/ping").openConnection() as HttpsURLConnection
            c.sslSocketFactory = factory(tm)
            c.hostnameVerifier = HostnameVerifier { _, _ -> true }
            c.connectTimeout = 3000
            c.readTimeout = 3000
            try {
                c.responseCode
            } finally {
                c.disconnect()
            }
            if (tm.seen.isEmpty()) null else tm.seen
        } catch (e: Exception) {
            null
        }
    }

    /** Eşleşme kanıtı: kod, sertifika parmak iziyle bağlanır; araya giren başka sertifika kodu öğrenemez. */
    private fun proof(code: String, fp: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(code.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return hex(mac.doFinal(fp.toByteArray(Charsets.US_ASCII)))
    }

    /** Ağda yayın (broadcast) yaparak Tessa çalışan PC'leri bulur. */
    fun discover(timeoutMs: Int = 2000): List<String> {
        val found = LinkedHashSet<String>()
        var sock: DatagramSocket? = null
        try {
            val sk = DatagramSocket()
            sock = sk
            sk.broadcast = true
            sk.soTimeout = 300
            val msg = "TESSA?".toByteArray()
            val targets = ArrayList<InetAddress>()
            targets.add(InetAddress.getByName("255.255.255.255"))
            try {
                val nis = NetworkInterface.getNetworkInterfaces()
                if (nis != null) {
                    for (ni in Collections.list(nis)) {
                        if (!ni.isUp || ni.isLoopback) continue
                        for (ia in ni.interfaceAddresses) {
                            val b = ia.broadcast
                            if (b != null) targets.add(b)
                        }
                    }
                }
            } catch (e: Exception) {
            }
            val end = System.currentTimeMillis() + timeoutMs
            var lastSend = 0L
            val buf = ByteArray(256)
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() - lastSend > 500) {
                    for (t in targets) {
                        try {
                            sk.send(DatagramPacket(msg, msg.size, t, UDP_PORT))
                        } catch (e: Exception) {
                        }
                    }
                    lastSend = System.currentTimeMillis()
                }
                try {
                    val p = DatagramPacket(buf, buf.size)
                    sk.receive(p)
                    val s = String(p.data, 0, p.length)
                    val h = p.address.hostAddress
                    if (s.startsWith("TESSA|") && h != null) found.add(h)
                } catch (e: SocketTimeoutException) {
                }
            }
        } catch (e: Exception) {
        } finally {
            try {
                sock?.close()
            } catch (e: Exception) {
            }
        }
        return found.toList()
    }

    private fun open(host: String, path: String, method: String, token: String?, readMs: Int, pinned: String = pin): HttpURLConnection {
        val c = URL("https://$host:$HTTP_PORT$path").openConnection() as HttpsURLConnection
        c.sslSocketFactory = factory(PinTrust(pinned, false))
        // Kimlik doğrulama parmak iziyle yapılır, IP adresinde ad kontrolü anlamsız
        c.hostnameVerifier = HostnameVerifier { _, _ -> true }
        c.requestMethod = method
        c.connectTimeout = 4000
        c.readTimeout = readMs
        c.useCaches = false
        if (!token.isNullOrEmpty()) c.setRequestProperty("X-Token", token)
        return c
    }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code == 401) throw AuthException()
        if (code < 200 || code > 299) throw IOException("HTTP $code")
    }

    fun ping(host: String): Boolean {
        return try {
            val c = open(host, "/ping", "GET", null, 1500, pin)
            c.connectTimeout = 1500
            val ok = c.responseCode == 200
            c.disconnect()
            ok
        } catch (e: Exception) {
            false
        }
    }

    /** Eşleşir; (token, pcAdı) döner. [fp]: eşleşmeden önce okunan sertifika parmak izi. Kod yanlışsa IOException("Kod yanlış"). */
    fun pair(host: String, code: String, deviceName: String, fp: String): Pair<String, String> {
        val c = open(host, "/pair?proof=${enc(proof(code, fp))}&name=${enc(deviceName)}", "POST", null, 8000, fp)
        c.doOutput = true
        c.setFixedLengthStreamingMode(0)
        try {
            c.outputStream.close()
            val rc = c.responseCode
            if (rc == 403) throw IOException("Kod yanlış")
            if (rc == 409) throw IOException("PC'de en fazla 4 cihaz eşleşebilir. Önce PC'de Ayarlar > Cihazlar'dan birini kaldır.")
            if (rc < 200 || rc > 299) throw IOException("HTTP $rc")
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            return Pair(j.getString("token"), j.optString("pc", host))
        } finally {
            c.disconnect()
        }
    }

    /** PC'de tablete gönderilecek dosya var mı? Yoksa en çok ~25 sn bekler (uzun bekleme). */
    /** Şu an bekleyen poll bağlantısı: "Uygulamayı kapat" anında kesebilsin diye. */
    @Volatile private var pollConn: HttpURLConnection? = null

    /** Bekleyen poll'u hemen keser (okuma hata verip döngü uyanır). */
    fun abortPoll() {
        try {
            pollConn?.disconnect()
        } catch (e: Exception) {
        }
    }

    fun poll(host: String, token: String): List<Item> {
        val c = open(host, "/poll", "GET", token, 40000)
        pollConn = c
        try {
            check(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val a = j.getJSONArray("items")
            val list = ArrayList<Item>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val text = if (o.has("text") && !o.isNull("text")) o.getString("text") else null
                fun str(k: String): String? = if (o.has(k) && !o.isNull(k)) o.getString(k) else null
                list.add(Item(o.getString("id"), o.optString("name"), o.optString("mime", "application/octet-stream"), o.optLong("size", -1), text,
                    str("conv"), o.optInt("cn", 0), str("err")))
            }
            // Tessa Win v27+: cihazın bağlı olduğu ağın adı
            State.net = if (j.has("net") && !j.isNull("net")) j.getString("net") else ""
            return list
        } finally {
            if (pollConn === c) pollConn = null
            c.disconnect()
        }
    }

    fun download(host: String, token: String, id: String, sink: (InputStream) -> Unit) {
        val c = open(host, "/file/$id", "GET", token, 30000)
        try {
            check(c)
            c.inputStream.use { sink(it) }
        } finally {
            c.disconnect()
        }
    }

    fun ack(host: String, token: String, id: String) {
        val c = open(host, "/ack/$id", "POST", token, 8000)
        c.doOutput = true
        c.setFixedLengthStreamingMode(0)
        try {
            c.outputStream.close()
            check(c)
        } finally {
            c.disconnect()
        }
    }

    /** [pdf]: PC Office dosyasını PDF'e çevirsin ("pdf=1"). Eski PC sürümleri bu parametreyi yok sayar, orijinali kaydeder. */
    fun upload(host: String, token: String, name: String, size: Long, source: () -> InputStream, onProgress: ((Long) -> Unit)? = null, pdf: Boolean = false) {
        val c = open(host, "/upload?name=${enc(name)}" + (if (pdf) "&pdf=1" else ""), "POST", token, 120000)
        c.doOutput = true
        c.setFixedLengthStreamingMode(size)
        try {
            c.outputStream.use { out ->
                source().use { inp ->
                    val buf = ByteArray(65536)
                    var sent = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sent += n
                        onProgress?.invoke(sent)
                    }
                }
            }
            check(c)
        } finally {
            c.disconnect()
        }
    }

    /** PC'nin panosuna metin (Tessa Win v26+). Eski PC sürümü yolu tanımazsa (404) false döner. */
    fun sendText(host: String, token: String, text: String): Boolean {
        val body = text.toByteArray(Charsets.UTF_8)
        val c = open(host, "/text", "POST", token, 15000)
        c.doOutput = true
        c.setFixedLengthStreamingMode(body.size)
        c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
        try {
            c.outputStream.use { it.write(body) }
            if (c.responseCode == 404) return false
            check(c)
            return true
        } finally {
            c.disconnect()
        }
    }

    /** PC'nin yapabildiği dönüşümler (Tessa Win v30+). */
    class Caps(val targets: Set<String>, val max: Long)
    /** PC dönüştürmeyi bilmiyor (eski Tessa Win): "PC'yi güncelle". */
    class OldPcException : IOException("PC'deki Tessa eski: PC'de Ayarlar > Güncelle")

    private fun errText(c: HttpURLConnection): String =
        try { c.errorStream?.bufferedReader()?.readText()?.trim().orEmpty() } catch (e: Exception) { "" }

    fun caps(host: String, token: String): Caps {
        val c = open(host, "/caps", "GET", token, 15000)
        try {
            if (c.responseCode == 404) throw OldPcException()
            check(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val a = j.optJSONArray("targets")
            val set = HashSet<String>()
            if (a != null) for (i in 0 until a.length()) set.add(a.getString(i))
            return Caps(set, j.optLong("max", 2L * 1024 * 1024 * 1024))
        } finally {
            c.disconnect()
        }
    }

    /**
     * Dönüştürme isteğinin bir dosyası (iş [job], [n] dosyanın [i]'ncisi). Son dosya gelince PC dönüştürmeye başlar,
     * sonuç poll ile (conv = job) gelir. Hata olursa PC'nin Türkçe mesajıyla IOException.
     */
    fun convert(host: String, token: String, job: String, i: Int, n: Int, name: String, to: String, opts: Map<String, String>,
                size: Long, source: () -> InputStream, onProgress: ((Long) -> Unit)? = null) {
        val q = StringBuilder("/convert?job=$job&i=$i&n=$n&name=${enc(name)}&to=${enc(to)}")
        for ((k, v) in opts) q.append("&").append(k).append("=").append(enc(v))
        val c = open(host, q.toString(), "POST", token, 120000)
        c.doOutput = true
        c.setFixedLengthStreamingMode(size)
        try {
            try {
                c.outputStream.use { out ->
                    source().use { inp ->
                        val buf = ByteArray(65536)
                        var sent = 0L
                        while (true) {
                            val r = inp.read(buf)
                            if (r < 0) break
                            out.write(buf, 0, r)
                            sent += r
                            onProgress?.invoke(sent)
                        }
                    }
                }
            } catch (e: IOException) {
                // PC isteği gövde bitmeden reddettiyse (ör. 413) asıl sebep yanıtta
                val code = try { c.responseCode } catch (x: Exception) { -1 }
                if (code == 404) throw OldPcException()
                if (code in 400..499) throw IOException(errText(c).ifEmpty { "HTTP $code" })
                throw e
            }
            val code = c.responseCode
            if (code == 404) throw OldPcException()
            if (code == 401) throw AuthException()
            if (code in 400..599) throw IOException(errText(c).ifEmpty { "HTTP $code" })
        } finally {
            c.disconnect()
        }
    }

    private val officeExt = setOf("doc", "docx", "ppt", "pptx", "xls", "xlsx")

    /** Word / PowerPoint / Excel dosyası mı (uzantıya göre)? */
    fun isOffice(name: String): Boolean = officeExt.contains(name.substringAfterLast('.', "").lowercase())

    /** Kayıtlı adres çalışıyorsa onu, değilse ağda arayıp bulduğunu döner. */
    fun resolveHost(ctx: Context): String? {
        pin = Prefs.pin(ctx)
        val saved = Prefs.host(ctx)
        if (saved.isNotEmpty() && ping(saved)) return saved
        for (h in discover()) {
            if (ping(h)) {
                Prefs.setHost(ctx, h)
                return h
            }
        }
        return null
    }
}

object Sender {
    fun toast(ctx: Context, msg: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
    }

    /**
     * Dosyaları bağlantı servisi üzerinden gönderir: servis ön planda olduğu için sistem gönderimi yarıda kesmez,
     * kopyalanmadan gönderilen dosyaların okuma izni de servise devredilir. Servis başlatılamazsa iş bu süreçte yapılır.
     */
    fun viaService(ctx: Context, items: List<Outgoing>, pdf: Boolean) {
        if (items.isEmpty()) return
        try {
            ctx.startService(BridgeService.sendIntent(ctx, items, pdf))
        } catch (e: Exception) {
            val app = ctx.applicationContext
            Thread { sendFiles(app, items, pdf) }.start()
        }
    }

    /**
     * Dosyaları PC'ye yollar; her dosyanın önbellek kopyası işi bitince hemen silinir. 100 MB üstünde ilerleme gösterir.
     * [pdf]: Office dosyaları "pdf=1" ile gider, PC onları PDF'e çevirir (diğer dosyalar etkilenmez).
     */
    fun sendFiles(ctx: Context, files: List<Outgoing>, pdf: Boolean = false) {
        Net.pin = Prefs.pin(ctx)
        val token = Prefs.token(ctx)
        var host: String? = Net.resolveHost(ctx)
        var ok = 0
        var err: String? = null
        var anyBig = false
        for (item in files) {
            val name = item.name
            // Uygulamadaki aktarım kartı her boyutta; ilerleme bildirimi sadece 100 MB ve üstünde
            val big = item.size >= Xfer.BIG
            if (big) anyBig = true
            try {
                var h = host ?: throw IOException("PC'ye ulaşılamadı. Tessa Win açık mı, telefonla PC aynı Wi-Fi'da mı?")
                val progress: (Long) -> Unit = { sent ->
                    if (Xfer.cancel) throw Net.CancelledException()
                    Xfer.update(ctx, sent)
                }
                val src = { item.open(ctx) }
                Xfer.begin(ctx, true, name, item.size, false, big)
                try {
                    Net.upload(h, token, name, item.size, src, progress, pdf && Net.isOffice(name))
                } catch (e: Net.AuthException) {
                    throw e
                } catch (e: Net.CancelledException) {
                    throw e
                } catch (e: IOException) {
                    h = Net.resolveHost(ctx) ?: throw e
                    host = h
                    Xfer.begin(ctx, true, name, item.size, false, big)
                    Net.upload(h, token, name, item.size, src, progress, pdf && Net.isOffice(name))
                }
                Xfer.finish(ctx, true, "")
                ok++
                try {
                    History.add(ctx, false, name, History.mimeOf(name), item.size, (item.origin ?: item.uri)?.toString())
                } catch (x: Exception) {
                }
            } catch (e: Net.CancelledException) {
                err = "iptal edildi"
                // "Uygulamayı kapat" ile iptal edildiyse bildirim çubuğunda Tessa bildirimi kalmasın
                if (Prefs.closed(ctx)) Xfer.clear(ctx) else Xfer.finish(ctx, false, "İptal edildi")
            } catch (e: Exception) {
                err = e.message ?: e.toString()
                Xfer.finish(ctx, false, "Gönderilemedi")
            } finally {
                item.cleanup()
            }
        }
        if (anyBig) return
        val anyPdf = pdf && files.any { Net.isOffice(it.name) }
        if (err == null) toast(ctx, "PC'ye gönderildi ($ok)" + (if (anyPdf) " · PDF'e PC'de çevriliyor" else "")) else toast(ctx, "Gönderilemedi: $err")
    }

    /**
     * Metni PC'ye gönderir: PC panosuna kopyalanır (Tessa Win v26+). Eski PC sürümünde ya da 1 MB'den uzunsa
     * metin dosyası (Not_....txt) olarak gider. Arka planda çalışır.
     */
    fun sendText(ctx: Context, text: String) {
        if (text.isEmpty()) return
        val app = ctx.applicationContext
        Thread {
            Net.pin = Prefs.pin(app)
            val token = Prefs.token(app)
            try {
                val host = Net.resolveHost(app) ?: throw IOException("PC'ye ulaşılamadı. Tessa Win açık mı, telefonla PC aynı Wi-Fi'da mı?")
                val bytes = text.toByteArray(Charsets.UTF_8).size
                val asClip = bytes <= 1024 * 1024 && Net.sendText(host, token, text)
                if (!asClip) {
                    val f = File(app.cacheDir, "share_" + System.nanoTime() + ".txt")
                    try {
                        f.writeText(text)
                        Net.upload(host, token, "Not_" + System.currentTimeMillis() + ".txt", f.length(), { f.inputStream() })
                    } finally {
                        f.delete()
                    }
                    toast(app, "PC'ye metin dosyası olarak gönderildi")
                } else {
                    toast(app, "Metin PC'nin panosuna kopyalandı")
                }
                History.add(app, false, "Metin", "text/plain", bytes.toLong(), null, text)
            } catch (e: Exception) {
                toast(app, "Metin gönderilemedi: " + (e.message ?: e.toString()))
            }
        }.start()
    }
}
