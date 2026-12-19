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
