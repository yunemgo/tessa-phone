package com.yunus.tessa

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Arka planda açık kalma ayarları: Android pil optimizasyonu muafiyeti, "Kısıtlı" pil modu ve
 * üreticiye özel pil yöneticileri (Samsung, Huawei/Honor, Xiaomi). Üretici ayarları programla
 * okunamaz; ilgili sayfa açılır, kullanıcı "Yaptım" ile onaylar.
 */
object Background {
    class Button(val label: String, val intents: (Context) -> List<Intent>)
    /** okWhenIgnoring: pil muafiyeti verilince bu adım kendiliğinden tamam sayılır ("Yaptım" gerekmez). */
    class Oem(val name: String, val text: String, val buttons: List<Button>, val okWhenIgnoring: Boolean = false)

    /** Android pil optimizasyonundan muaf mı (sistem penceresiyle verilir, programla okunabilir). */
    fun ignoring(c: Context): Boolean = try {
        (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
    } catch (e: Exception) {
        true
    }

    /** Uygulama bilgisi > Pil > "Kısıtlı" seçili mi (arka planda hiç çalışamaz). */
    fun restricted(c: Context): Boolean = try {
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isBackgroundRestricted
    } catch (e: Exception) {
        false
    }

    private fun comp(pkg: String, cls: String) = Intent().setComponent(ComponentName(pkg, cls))

    private fun appInfo(c: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))

    /** Bu telefonun üreticisine özel adım; yoksa null. */
    fun oem(): Oem? {
        val m = (Build.MANUFACTURER ?: "").lowercase()
        return when {
            m.contains("samsung") -> Oem(
                "Samsung",
                // Pil muafiyeti verilince Samsung uygulamayı "Kısıtlamasız" yapar; o zaman "Hiç uyumayan
                // uygulamalar" listesinde görünmez. Bu yüzden doğrudan uygulama bilgisini açıyoruz.
                "Açılan uygulama bilgisi sayfasında Pil → Kısıtlamasız seçili olsun.",
                listOf(Button("Uygulama bilgisini aç") { c -> listOf(appInfo(c), Intent(Settings.ACTION_SETTINGS)) }),
                okWhenIgnoring = true
            )
            m.contains("huawei") || m.contains("honor") -> Oem(
                if (m.contains("honor")) "Honor" else "Huawei",
                // Tarif yoldan bağımsız yazıldı: hangi sayfa açılırsa açılsın (MatePad 11.5'te başlatma sayfası
                // açılamadı) kullanıcı Ayarlar'dan başlayarak yolu bulabilsin.
                "Ayarlar → Pil → Uygulama başlatma → Tessa Phone anahtarını kapat → açılan pencerede üç anahtarı aç " +
                    "(Otomatik başlatma, İkincil başlatma, Arka planda çalıştır).",
                listOf(Button("Uygulama başlatma ayarını aç") { _ ->
                    listOf(
                        comp("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                        comp("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                        comp("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                        comp("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
                        // Pil sayfası (Uygulama başlatma bunun içinde)
                        comp("com.huawei.systemmanager", "com.huawei.systemmanager.power.ui.HwPowerManagerActivity"),
                        comp("com.hihonor.systemmanager", "com.hihonor.systemmanager.power.ui.HwPowerManagerActivity"),
                        Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                        // Son çare: Ayarlar'ın kendisi (tarif buradan başlıyor)
                        Intent(Settings.ACTION_SETTINGS)
                    )
                })
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> Oem(
                "Xiaomi",
                "1) Otomatik başlatma listesinde Tessa Phone'u aç.\n" +
                    "2) Pil tasarrufu sayfasında 'Kısıtlama yok'u seç.",
                listOf(
                    Button("1) Otomatik başlatmayı aç") { c ->
                        listOf(
                            comp("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
                            appInfo(c)
                        )
                    },
                    Button("2) Pil tasarrufunu aç") { c ->
                        listOf(
                            comp("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                                .putExtra("package_name", c.packageName)
                                .putExtra("package_label", "Tessa Phone"),
                            appInfo(c)
                        )
                    }
                )
            )
            else -> null
        }
    }

    /** Gereken her şey tamam mı (tamamsa kart gizlenir). */
    fun allDone(c: Context): Boolean = ignoring(c) && !restricted(c) && oemOk(c)

    /** Üretici adımı tamam mı: üretici yok, "Yaptım" denmiş ya da (Samsung) pil muafiyeti zaten verilmiş. */
    fun oemOk(c: Context): Boolean {
        val o = oem() ?: return true
        return Prefs.oemDone(c) || (o.okWhenIgnoring && ignoring(c))
    }

    /** Adayları sırayla dener; açılmayan (yok ya da dışa kapalı) sayfayı atlar. */
    fun open(a: Activity, intents: List<Intent>): Boolean {
        for (i in intents) {
            try {
                a.startActivity(i)
                return true
            } catch (e: Exception) {
            }
        }
        return false
    }

    fun openAppInfo(a: Activity) = open(a, listOf(appInfo(a), Intent(Settings.ACTION_SETTINGS)))

    /** Sistem penceresi: "Pil optimizasyonunu yoksay". Açılmazsa genel liste. */
    fun requestIgnore(a: Activity) {
        open(
            a,
            listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + a.packageName)),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                appInfo(a)
            )
        )
    }
}
