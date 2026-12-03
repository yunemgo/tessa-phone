# Tessa Phone değişiklik notları

En yeni sürüm en üstte. Uygulama açıksa güncellemek için: Tessa Phone > Güncellemeyi denetle.
Tüm sürümler: [Releases](https://github.com/yunemgo/tessa-phone/releases)

## v19 (2026-12-03)
- PC'de 4 cihaz eşleşmişken yeni eşleşme denenirse "HTTP 409" yerine ne yapılacağını söyleyen bir mesaj çıkıyor.

## v18 (2026-12-03)
- Hızlı ayar kutucuğu dokunduğun anda tepki veriyor: kapatırken hemen sönük renge geçip "Kapanıyor...", açarken hemen renklenip "Açılıyor..." yazıyor. İş bitince "Kapalı", "Bağlı" ya da "Bağlanıyor" görünüyor.
- Kutucuğa art arda basınca artık açılıp kapanıp durmuyor: ilk dokunuştan sonraki birkaç saniyedeki basmalar yok sayılıyor.

## v17 (2026-12-03)
- Tessa kapalıyken Paylaş > Tessa yapınca artık uygulamaya girmen gerekmiyor: Tessa kendisi açılıyor, PC'ye bağlanıyor ve dosyayı gönderiyor. Bu sırada küçük bir "Bağlanıyor..." penceresi görünüyor.
- PC bulunamazsa "PC bulunamadı, aynı ağda mısın?" yazıyor. Dosya kaybolmuyor, "Tekrar dene"ye basabilirsin. Bildirimdeki "Dosya gönder" de aynı şekilde çalışıyor.
- Yeni hızlı ayar kutucuğu "Tessa": dokununca Tessa açılıyor ya da kapanıyor, altında durum yazıyor (Bağlı, Bağlanıyor, Kapalı, Eşleşmedi). Uzun basınca uygulama açılıyor. Ana ekrandaki "Hızlı ayar kutucuğu" kartından ekleyebilirsin.
- Gönderilen dosyaların geçici kopyaları gönderim bitince hemen siliniyor, telefonda yer kaplamıyor.
- Telefonda yer azken büyük dosyalar da gönderilebiliyor.

## v16 (2026-12-03)
- Bildirimler kapalıysa ana ekranda uyarı çıkıyor. "Bildirimleri aç" butonu doğrudan ilgili ayarı açıyor. İstemezsen "Bildirimsiz kullan"a bas: uyarı bir daha çıkmaz, altta küçük bir hatırlatma kalır.
- Bildirimler kapalıyken PC'den gelen dosyalar, uygulamayı açınca "Sen yokken X dosya geldi" diye listeleniyor. Dosyaya dokununca açılıyor.
- Bildirim izni artık sadece ilk açılışta bir kez soruluyor.

## v15 (2026-12-02)
- Eşleştirme kartındaki metin, kodun PC'de nerede olduğunu doğru gösterecek şekilde düzeltildi.

## v14 (2026-12-02)
- Huawei/Honor: ayar tarifi netleştirildi (Ayarlar → Pil → Uygulama başlatma), açılabilecek sayfalar genişletildi.

## v13 (2026-12-02)
- Yeni ilk açılış sırası: bildirim izni, arka planda çalışma, sonra eşleştirme.

## v12 (2026-12-02)
- Samsung: Pil muafiyeti verildiyse adım otomatik tamam sayılıyor, buton doğrudan uygulama bilgisini açıyor.

## v11 (2026-12-02)
- Arka planda çalışma kartı: pil optimizasyonu ve Samsung, Huawei, Honor, Xiaomi yönlendirmeleri.
- Uygulama içinden güncellemeden sonra kendiliğinden yeniden başlıyor.

## v10 (2026-12-02)
- Güncelleyici: gerçek hata sebepleri gösteriliyor, indirme doğrulanıyor, yavaş bağlantıda zaman aşımı yok.

## v9 (2026-12-02)
- Bildirimde "Uygulamayı kapat" düzeltildi, "Dosya gönder" butonu eklendi (çoklu dosya seçimi).

## v8 (2026-12-02)
- Uygulama içindeki gönder butonunda da PDF sorusu. 15 saniye cevap verilmezse orijinal gidiyor.

## v7 (2026-12-02)
- Paylaş menüsünde Office dosyaları için PDF seçeneği.

## v6 (2026-12-02)
- TLS sertifika parmak izi sabitleme ve yeni imza anahtarı.

## v5 (2026-11-30)
- Aktarım ilerlemesi bildirimde görünüyor, aktarım bildirimden iptal edilebiliyor.
- Büyük dosya aktarımı kesilirse yeniden deneniyor.

## v4 (2026-11-30)
- Yeni görünüm: eşleştirme, gönderme ve ayarlar kartlarla düzenlendi.
- Kalıcı bildirimde "Uygulamayı kapat" butonu.

## v3 (2026-11-30)
- Uygulamanın adı "Tessa Phone" oldu (içerik v2 ile aynı).

## v2 (2026-11-30)
GitHub'daki adı: Tessa Tablet 2 (etiket apk-2).
- Uygulama içinden güncelleme: "Güncellemeyi denetle" butonu.

## v1 (2026-11-30)
GitHub'daki adı: Tessa Tablet 1 (etiket apk-1).
- İlk sürüm: Paylaş > Tessa ile PC'ye dosya gönderme, PC'den gelen dosyaları kaydetme.
- 6 haneli kodla eşleşme, PC'yi ağda kendiliğinden bulma, arka planda bağlantı.
