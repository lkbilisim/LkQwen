# Mehir AI Mobil – OpenUltron Android uyarlaması

Bu çalışma LkQwen'e aittir; LodosKentHost üzerindeki diğer Mehir AI projesi
değiştirilmemiştir.

## Kaynak ve bağımlılık
- OpenUltron kaynak projesinin tamamı `vendor/OpenUltron` Git alt modülünde
  c80aa57818102074798c1379539412c5e11f9794 commit'ine sabitlenmiştir.
  OpenUltron, OpenJarvis'in Apache 2.0 lisanslı türevidir; ayrı ikinci bir
  OpenJarvis motoru yüklenmez.
- Android derlemesi tüm `src/ultron` Python paketini taşır, üç paket
  başlatıcısında masaüstü/bulut eklentilerinin otomatik kaydını kapatır.
  Kaynak alt modülü değiştirilmez. LICENSE ve NOTICE APK'ya da taşınır.
- Chaquopy Android üzerinde Python 3.11; ARM64. Başka cihazda / sunucuda
  koşan bir Python servisi gerekmez.
- Orijinal OrchestratorAgent, ToolExecutor, AgentRegistry, ToolRegistry,
  LoopGuard ve CalculatorTool gerçekten çalıştırılır.
- Mevcut llama.cpp yerel ARM64 motoru ve 2B Q6_K GGUF modeli korunur.
  Python, Java köprüsünden yalnızca cihazdaki loopback motoruna ulaşır.
- Türkçe telefon görevleri için AndroidCommand araç adaptörü önerilen
  komutu ActionRouter ile doğrular. İcra, gerekirse kullanıcı onayı,
  izinler ve gerçek sonuçlar mevcut Java telefon araçları tarafından yönetilir.
  Modelin bir araç çağrısı üretmesi işlemin icra edildiği anlamına gelmez.
- Doğrudan tanınan telefon komutları, e-posta erişimi, özel raporlar ve
  mikrofon/seslendirme mevcut native Android yollarını kullanmayı sürdürür.
- Masaüstü pilotu, tray UI, PC otomasyonu, bulut sağlayıcıları ve diğer
  desktop özellikleri kaynakta tam olarak bulunur fakat Android runtime'da
  etkin değildir. Bunların tümü Android'e taşınmış sayılmaz.
- Uyandırma motoru bu ilk entegrasyonda değiştirilmemiştir. Gerçek Türkçe
  mikrofon deneyiminin ve Android arka plan davranışının doğrulanması gerekir.

## Test
`scripts/prepare_ultron.py` orijinal paketi üretir.
`tests/test_ultron_android.py` gerçek upstream ajan/aracı Python'da çalıştırır;
yerel model yanıtları bu sözleşme testinde simüledir. APK derlemesi, lint ve
imza kontrolü ayrı CI kapılarıdır; fiziksel Android cihaz testi değildir.

## 0.9.1 gerçek model denetimi
0.9.0 derlenmesi, APK içeriği ve Python sözleşme testleri geçti. Ancak Linux
CPU üzerinde gerçek Q6 modelinde hesaplama başarılıyken serbest biçimli
Android uygulama isteği doğrulamayı geçemedi. Bu nedenle Android uygulama
açma, kişi arama, saatli alarm ve diğer komutlar için ayrı şemalı upstream
BaseTool adaptörleri tanımlandı. Gerçek Q6 üzerinde bu araçlara ilişkin
model testleri artık derlemenin zorunlu önkoşuludur. Gerçek Android cihaz
eylemleri/yetkileri ve mikrofon performansı hâlâ fiziksel test gerektirir.


## 0.9.2 Türkçe ses / uyandırma değişikliği
0.9.1 kullanıcının telefonunda mikrofon etkin ve bekleme durumu görünmesine
rağmen "Hey Mehir" algılanmadı. Önceki MFCC/DTW profil eğitimi eşikleri
tanıtım kabulünün gerçek algılamayı garanti etmediğini gösteriyordu.
Bu yöntem ve Vosk + Whisper çift motoru çalışma zamanından kaldırıldı.

- Gerçek hazır Türkçe Seda v0.2 c8 transducer (atasoglu, sabit revizyon
  032365c4fbe10411e3ae367b5f2e8eabb0711a82), CC BY-SA 4.0, değişiklik yok.
- Sherpa-ONNX 2.0.4 yerel anahtar kelime API ve konuşma tanıma API. Aynı
  upstream transducer modelinin c8 (hızlı uyanma) ve c32 (komut) ONNX
  dışa aktarımları ile upstream RNN dil modeli (0.3 ölçek) kullanılır;
  iki ses decoder eşzamanlı yüklenmez. İki model dışa aktarımı APK
  boyutunu büyütür; ayrı bir Vosk/Whisper motoru çalışmaz.
- Beklemede yalnızca native KWS; genel metne çevirme çalışmaz. Herhangi bir
  ses kaydı yazılmaz. Ayarlanabilir uyandırma ifadesi, modelin gerçek
  BPE sözcüklerine dönüştürülür. Eski üç ses örneği gereksinimi kaldırıldı.
- Hazır olunca kullanıcıya sesli geri bildirim, asistan konuşurken bekleme
  motoru sıfırlanır; asistan kendi sesinden uyandırılmaz.
- İlk fizibilite testinde tam model 4/4 sentetik "Hey Mehir" örneği,
  0/9 yanlış uyandırma; küçük model 3/4. Tam model tercih edildi. Sonraki
  testte negatif küme 12 ifadeye çıktı, 0 yanlış uyanma. c8 komut tanıma
  2/3, c32 + RNN LM 3/3 sentetik komutun gerekli sözcüklerini tanıdı.
  Bu yüzden uyanmada c8, komutlarda c32 seçildi. İkinci tekrarda alarm
  komutu kaçırıldı; hazır native hotword sözlüğüne yaygın telefon ve
  uygulama adları eklendi, testler bu gerçek ayarlarla yeniden çalışır.
- Derleme, aynı sabit model ve kesin KWS ayarlarıyla gerçek sinir ağı
  testini, Android BPE kodlama eşitliği, yerel model ve imza doğrulamasını
  zorunlu kılar. Sintetik örnekler fiziksel cihaz performansını kanıtlamaz.
- Mevcut zekâ modeli, OpenUltron entegrasyonu, arayüz ve telefon araçları
  korunmuştur. Gerçek telefon mikrofonu/HyperOS arka plan kullanımı ve
  gerçek konuşma doğruluğu ayrıca sınanmalıdır.

## 0.9.3 — Gelen kutuları ve hatırlatıcılar
- 0.9.2 ses/uyandırma/yerel model motorları, OpenUltron kodu ve görsel tasarım korunur.
- Türkçe tarih/saat ayrıştırıcısı gerçek Android AlarmManager kullanır. İki ekran görüntüsündeki 'otuz aralık iki bin yirmi altıya' ve 'otuz on iki iki bin yirmi altı' 30 Aralık 2026 çıkar; saat eksikse sorulur. Geçmiş/geçersiz tarih reddedilir. Bildirim ve kesin alarm izni yoksa planlandığı söylenmez. Yerel kayıt yeniden başlatma sırasında tekrar kurulur.
- Gmail IMAP READ_ONLY / PEEK ile sunucu unread (SEEN=false) araması yapar. Okunmuş iletiler yerine geçirilmez; gönderen, tarih ve sınırlı metin içeriği verilir. Kullanıcı bir kez kendi hesap bağlantısını kurar.
- Outlook gerçek Microsoft Graph GET /me/mailFolders/inbox/messages, isRead=false ve delegated Mail.Read (offline_access) kullanır. Kullanıcı kendi public-client Entra uygulama kimliğini girer ve resmi Microsoft sayfasında onaylar. Client secret / parola istenmez, yenileme anahtarı AndroidKeyStore ile şifrelenir. Gerçek hesap bağlantısı cihazda test edilmelidir.
- Seçili kurulu haberleşme uygulamalarında AccessibilityService sadece açık komut sırasında görünür gelen kutusu satırlarını sınırlı sayfada okur. Yalnız görünen açık okunmamış işareti raporlanır; gönderen/zaman ayrı olarak doğrulanamıyorsa bu belirtilir. Uygulamanın ekran arayüzü değişebilir; tam mesaj gövdesi, bütün gönderiler veya tam geçmiş garantisi yoktur. Mesajı açma/gönderme/silme/okundu işaretleme yapılmaz. Ekran kaydı veya arka planda veri toplama yok; parola alanları ve doğrulama kodları raporlanmaz. Kullanıcı Android'de tek seferlik erişim verir ve uygulamaları bizzat seçer.
- Bildirim raporu ayrı araçtır; etkin bildirimler okunmamış iletiler olarak belirtilmez. Kaldırılan bildirimler önizleme listesinden kaldırılır.
- Testler: iki ekran görüntüsü için tarih regresyonu, saat/tarih/relative/hafta günü, geçersiz/geçmiş zaman, mesajlaşma yönlendirmesi ve unread alanı kanıtı. Cihaz ve gerçek sağlayıcı hesabı testi gereklidir.

- Son sentetik ses tekrarları: birinde 4/4 uyanma, 2/3 komut; diğerinde 3/4 uyanma, 2/3 komut; iki testte 0/12 yanlış uyanma. Kaynak dosyaları ve paketlenen model ayarları 0.9.2 ile birebir doğrulanırsa yalnız özellik önizlemesi üretilebilir, ana sürümün ses kapısı gevşetilmez. Başarısız ses sonucu açıkça sürüm notunda yer alır.
