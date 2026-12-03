# Tessa Phone

[![Son sürüm](https://img.shields.io/github/v/release/yunemgo/tessa-phone?label=Son%20s%C3%BCr%C3%BCm)](https://github.com/yunemgo/tessa-phone/releases/latest)
· [Değişiklik notları (CHANGELOG)](CHANGELOG.md)

> **English summary:** Tessa Phone is the Android companion of [Tessa Win](https://github.com/yunemgo/tessa-win).
> Share any file to your Windows PC with Share > Tessa, and receive files sent from the PC into your Gallery or
> Downloads. Transfers stay on your local network, TLS encrypted, with no cloud or account. Android 10 or newer.

Telefonundan ya da tabletinden PC'ye, PC'den telefona kablosuz dosya gönder. [Tessa Win](https://github.com/yunemgo/tessa-win) ile birlikte çalışır.

![Tessa Phone](docs/ana-ekran.jpg)

## Kurulum
1. Önce PC'ye [Tessa Win](https://github.com/yunemgo/tessa-win#kurulum) kur.
2. Telefonda [Releases](https://github.com/yunemgo/tessa-phone/releases/latest) sayfasını aç ve **Tessa-Phone.apk**'yı indir.
3. İndirilen dosyaya dokun. "Bu kaynaktan yüklemeye izin verilmiyor" derse **Ayarlar**'a dokun,
   **Bu kaynaktan izin ver** anahtarını aç, geri dön ve **Yükle**.
   Play Protect uyarı verirse **Ayrıntılar > Yine de yükle**. (Uygulama Play Store'da olmadığı için çıkar.)
4. Tessa'yı aç ve **bildirim iznine** izin ver.

> **Huawei notu:** HarmonyOS 5 / NEXT çalıştıran yeni Huawei cihazlarda Android uygulamaları (APK) kurulmaz.
> Ayarlar > Cihaz hakkında'dan kontrol et; EMUI veya HarmonyOS 2–4 ise sorun yok.

**Güncelleme:** Uygulamadaki **Güncellemeyi denetle** butonu. Yeniden indirmen gerekmez.

## Arka planda çalışma
PC'den gelen dosyaları alabilmek için Tessa'nın arka planda açık kalması gerekir; birçok telefon pil tasarrufu
için uygulamaları kapatır. İlk açılışta bir pencere çıkar: **Ayarla**'ya dokun ve adımları izle.

- **Pil optimizasyonu:** Tessa için kapatılır (telefon sorar, İzin ver).
- **Huawei / Honor:** Ayarlar > Pil > Uygulama başlatma > Tessa Phone anahtarını kapat, açılan pencerede üç
  anahtarı da aç (Otomatik başlatma, İkincil başlatma, Arka planda çalıştır). Sonra Tessa'da **Yaptım**.
- **Samsung:** Uygulama bilgisi > Pil > **Kısıtlamasız**.
- **Xiaomi:** Otomatik başlatma listesinde Tessa Phone'u aç, pil tasarrufunda "Kısıtlama yok" seç.

Her şey tamamsa kart kaybolur. Sonra kontrol etmek için ana ekrandaki **Arka planda çalışma** butonu.

![Arka planda çalışma kartı](docs/arka-plan.jpg)

## Eşleşme
1. PC'de Tessa'nın kurulum sihirbazındaki **Telefonu eşleştir** adımında 6 haneli kod görünür
   (sonradan: adanın üstüne gel > sağ üstteki dişli > Ayarlar).
2. Telefonda Tessa > **Ayarlar** sekmesinde kodu yaz, **Eşleştir**.
3. İki ekrandaki **Güvenlik parmak izi** aynı olmalı. Aynıysa bağlantı güvenli.

Telefon ve PC aynı Wi-Fi'da olmalı (ya da PC telefonun hotspot'una bağlı). Telefon PC'yi bulamazsa
[Tessa Win sık sorunlar](https://github.com/yunemgo/tessa-win#sık-sorunlar) bölümüne bak.

## Kullanım
Uygulamada alt menü: **Ana** (durum, gönderme butonları, aktarım, son gelenler), **Geçmiş** (gelen ve gidenler),
**Ayarlar** (eşleştirme, bağlantı ayrıntıları, arka planda çalışma, bildirimler). Geniş ekranda Ana ile Geçmiş yan yana.

- **Telefondan PC'ye:** Ana ekrandaki **Dosya gönder**, **Fotoğraf / video**, **Son ekran görüntüsü**, **Metin gönder**;
  ya da herhangi bir uygulamada **Paylaş > Tessa**, ya da Tessa bildirimindeki **Dosya gönder**.
  Word/PowerPoint/Excel dosyalarında "PDF mi, orijinal mi?" sorusu çıkar; PDF'e çeviriyi PC yapar.
  Metin PC'nin panosuna kopyalanır.
- **PC'den telefona:** Gelen resimler Galeri'de Resimler > Tessa'ya, videolar Filmler > Tessa'ya, diğer dosyalar
  İndirilenler > Tessa'ya kaydedilir. Gelen metin "Metin geldi" bildirimiyle gelir: **Kopyala**, bağlantıysa **Aç**.
- **Ekran görüntülerini otomatik gönder** (Ayarlar): telefonda ekran görüntüsü alınca PC'ye kendiliğinden gider.
  Fotoğraflar izni ister; Android 14+'ta "Tümüne izin ver" seçilmeli ("Sadece seçili fotoğraflar"la yeni görüntüler görünmez).
- **Kapatmak:** Bildirimdeki **Uygulamayı kapat**. Tessa tamamen kapanır, telefon açılışında da başlamaz;
  uygulamayı açınca tekrar çalışır.

## Gizlilik
Hiçbir veri toplanmaz. Dosyalar sadece yerel ağda, eşleşmiş PC ile TLS şifreli olarak gider; bulut ya da hesap yok.
İnternet sadece güncelleme kontrolü için kullanılır. Geçmiş listesi sadece telefonda, uygulamanın kendi klasöründe durur.
Fotoğraflar izni sadece ekran görüntüleri için kullanılır (sen açarsan); konum izni istenmez.

## Hata bildirimi
[Issues](https://github.com/yunemgo/tessa-phone/issues) sayfasından yeni kayıt aç: telefon modeli, Android sürümü,
Tessa sürümü, ne olduğu ve mümkünse ekran görüntüsü.

## Lisans
[MIT](LICENSE)

---

## Gelişmiş
**Derleme ve imza:** APK'yı GitHub Actions derler ve imzalar. Repo > Settings > Secrets and variables > Actions altında:
- `KEYSTORE_BASE64`: imza anahtarı dosyasının (.pfx) base64 hali
- `KEYSTORE_PASSWORD`: anahtar dosyasının şifresi

Anahtar dosyası asla depoya konmaz. Kaybedilirse mevcut kullanıcılara güncelleme gönderilemez.
