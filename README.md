# Tessa Phone

Tessa Win ile eşleşen Android uygulaması (Android 10+). Paylaş > Tessa ile dosyayı PC'ye gönderir,
PC'den gönderilen dosyaları Galeri / İndirilenler klasörüne kaydeder. Dış kütüphane yok.

## Kurulum
`Releases` bölümünden APK'yı indir, kur ("bilinmeyen kaynaklardan yükleme"ye izin ver). Uygulamayı aç,
bildirim iznini ver, "Pil kısıtlamasını kaldır"a bas, PC'deki 6 haneli kodu girip Eşleştir'e bas.

## Gizlilik
Hiçbir veri toplanmaz. Dosyalar yalnızca aynı ağdaki eşleşmiş PC ile TLS şifreli olarak paylaşılır.
İnternet sadece güncelleme kontrolü için kullanılır.

## Sorun bildirme
**Issues** sekmesinden yeni kayıt aç: telefon modeli, Android sürümü, Tessa sürümü, ne olduğu ve ekran görüntüsü.

## Derleme ve imza (geliştirici notu)
APK'yı GitHub Actions imzalar. Repo > Settings > Secrets and variables > Actions altında şu iki secret olmalı:
- `KEYSTORE_BASE64`: imza anahtarı dosyasının (.pfx) base64 hali
- `KEYSTORE_PASSWORD`: anahtar dosyasının şifresi

Anahtar dosyasını asla depoya koyma ve kaybetme: kaybedersen mevcut kullanıcılara güncelleme gönderemezsin.
