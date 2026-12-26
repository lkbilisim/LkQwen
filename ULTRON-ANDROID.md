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

## 0.9.4 — Görev yaşam döngüsü ve uygulama operatörü
- Mevcut 0.9.2 ses motorları, OpenUltron alt modülü, cihaz içi llama.cpp ve
  kullanıcı tasarımı korunur. Ayrı bilgisayar Mehir projesine dokunulmaz.
- Alarm kurma, gösterme, iptal, tüm alarmları iptal, çalan alarmı erteleme,
  tekrar kapatma/düzenleme ayrıştırılır; negatif/çelişkili istek yeni alarm
  yaratmaz. Android ACTION_DISMISS_ALARM/ACTION_SNOOZE_ALARM kullanılır.
  Saat uygulaması son sonucu bildirmeyebilir; uygulamaya istek gönderildiği
  söylenir. Tekrarlayan alarmı tamamen devre dışı bırakma/düzenleme ortak
  API ile garanti edilemediğinden Saat ekranı açılır, başarı uydurulmaz.
- Yerel hatırlatıcı/görevler listelenir, kesin başlık veya liste sıra numarası
  üzerinden silinir; birden çok eşleşme varsa seçim gerekir. Açık "tüm"
  komutu dışında toplu silme yok. Android PendingIntent iptal edilir,
  kalıcı kayıt kaldırılır. Telefonun gerçek saat/tarih ayrıştırıcısı korunur.
- Seçili ve yetkilendirilen uygulamalarda gerçek AccessibilityNodeInfo
  kullanılarak isimli konuşma açma, görünür metin okuma, boş yazma alanına
  yazma ve ancak açık gönder komutunda doğrulanmış gönder düğmesine basma
  desteklenir. Paket, ekran başlığı, alıcı, düzenlenebilir alan ve yazılan
  metin doğrulanır; koordinat makrosu, parola alanı, mevcut taslağın üzerine
  yazma, arka plan ekran kaydı veya rastgele düğme tıklama yoktur.
  Ekran şeması değiştiğinde işlem durur. Açılan ileti uygulama tarafından
  okundu işaretlenebilir; genel inbox taraması salt okunurdur.
  SMS ve e-posta Android yazma intent'leri ile taslak olarak açılır;
  gönderilmediyse açıkça belirtilir. WhatsApp ülke kodlu numara veya tanımlı
  eş için resmî wa.me metin bağlantısı; alıcıya teslim garantisi yoktur.
  Özel yazma/okuma kayıtları normal sohbet hafızasına aktarılmaz.
- Ekran erişimi verilmiş ve seçili Gmail/Outlook uygulamasının açık oturumu
  öncelikli; gerçek API posta kutusu bağlantısı isteğe bağlıdır.
- Dengeli 2B Q6_K (1,57 GB) model korunur; isteğe bağlı 4B Q6_K (3,53 GB)
  yüksek kalite profili eklenir. Dosyalar SHA-256 doğrulanır; iki model aynı
  anda yüklenmez. 4B daha geniş RAM gerektirir; 5 GB fiziksel bellek altı
  engellenir, bağlam 2048 token; Android düşük bellek durumu kontrol edilir.
  Kalite yedeği MehirAI-Kalite.gguf, dengeli yedek MehirAI.gguf; ikincisi
  silinmez. Dosya adı model markası içermez, model import korunur.
- Test: PhoneOperationsSelfTest (47 kontrol), önceki TaskIntent, alarm,
  tarih, inbox ve ActionRouter regresyonları. CI iki gerçek model için ayrı
  Linux CPU çalıştırma kapısı, Android lint, derleme ve APK imzası doğrulaması.
  4B fiziksel POCO performansı, üçüncü taraf uygulamaların gerçek hesabındaki
  ekran şemaları ve teslim durumu test edilmeden kararlı sürüm ilan edilmez.


### 0.9.5 lifecycle and command correctness

- Explicit wake enablement is persisted independently of the activity and service lifetime. Sticky microphone service restoration only applies to opted-in wake mode with permission and accepted local-model terms; manual speech does not restart. Closing the recent task is not an opt-out. Android force-stop, microphone restrictions, OEM process management, and locked-device action restrictions still apply.
- Finite Turkish alarm imperatives no longer confuse relative verbs ("kurduğun", "ayarladığın") with a new creation request. For a specified time/date cancellation, target the exact reported next alarm only; if not verified, show the alarm list instead of sending a nearest-match dismissal. The native Clock determines the actual outcome.
- Numeric/spoken plan aliases, conflicting dates, relative days with explicit time, and persisted reminder drafts are covered by deterministic checks. Once notification/exact-alarm access is enabled, a complete pending reminder resumes once. A reminder blocked by its notification channel is retained instead of marked delivered.
- The setup checklist preselects supported standard permissions and, on explicit first-time inbox configuration, the supported installed applications. User choices (including no inbox applications) persist. Android retains control over each privileged grant. Special permission status and settings are reachable in one panel.
- CI publication requires both live Q6 model tests and native voice diagnostics, regressions, Android build, lint and APK signature checks. Device/account-specific behavior remains a manual test requirement.
- The initial strict voice gate caught a Turkish hour misrecognition ("yediye" → "hediye"). Contextual number/hour phrases were added to the shared native ASR hotword generator for all twelve hour values and four time contexts; added distinct hour and ordinary gift-language validation samples. No post-transcription substitution or lowered voice acceptance threshold.
- The expanded diagnostic recognized "saat on iki toplantıyı hatırla" instead of "hatırlat". Both inflections now route identically only in time-qualified reminder requests, verified by a production parser regression; ordinary memory commands remain separate.
- Wider native KWS beam (16 paths rather than 8) retains more candidate token paths; detection threshold and zero-false-positive gate remain unchanged. Compilation/lint can now run for diagnostic purposes even if a model/voice gate fails; no release publication is permitted unless both gates and the build pass. Added full-list synonyms and a time-qualified clipped reminder verb regression.

### 0.9.6 — Telefon oturumları ve Türkçe komut algılama

- Gmail, Outlook ve desteklenen diğer uygulamaların telefondaki açık oturumu
  normal erişim yoludur. İsteğe bağlı IMAP/Graph ayarları ayrı gelişmiş
  menüye taşındı; önceki kayıtlı bağlantılar dahil, açık sunucu tercihi
  verilmedikçe kullanılmaz. Uygulama seçimi ve tek seferlik Android
  erişilebilirlik izni gerekir; ayrı hesap girişi veya parola istenmez.
- İlk okuma komutu, ilgili uygulama seçildikten ve izin verildikten sonra
  aynı etkinlik yaşam döngüsünde bir kez devam eder. Süre sınırı iki dakika;
  iptal, başka komut veya süreç kapanışında bekleyen işlem silinir.
  İzin verilmediyse gerçek erişim/okuma iddia edilmez.
- Gelen kutusu ekranı doğrulanamadığında yalnız benzersiz ve açıkça
  etiketlenmiş liste sekmesine geçiş denenir. Sıfır, boş veya false
  okunmamış sayacı tek başına kanıt sayılmaz. Hassas kodlar raporlanmaz;
  tarama görünür, erişilebilir önizlemelerle sınırlıdır, tam kutu garantisi yok.
- Aynı yerel Seda akustik modeli ve mevcut KWS çalışma biçimi korunur.
  Türkçe komut bağlamları (posta, mesaj, alarm, hatırlatma, iptal) genişletildi;
  ASR beam 8→16, komut ön tamponu 360→480 ms, ses sonu kararı komut
  uzunluğuna göre 800/920 ms ve sıfır ekleme 1.25 s. Başlamış konuşmada
  yumuşak heceler için daha düşük devam eşiği, yankı engeli yoksa oynatım
  koruması değişmez. KWS eşikleri, model dosyaları ve tasarım değişmedi.
  Android cihaz üzerindeki gecikme, pil ve ortam gürültüsü etkisi ölçülmedi.
- AccessVoiceSelfTest erişim politikası, uygulama kapsamı, okunmamış kanıtı
  ve kayıt eşiğini sınar. Ses değerlendirmesine iki yeni posta/alarm
  komutu eklenmiştir; her iki yerel model, ses, regresyon, lint ve imza
  kapıları geçmeden APK önizlemesi yayımlanmaz.
- İlk genişletilmiş ses testi 4/4 uyandırma, 0/17 yanlış uyandırma ve
  7/8 komut doğruladı; Gmail marka adı yanlış tanındığı için yayın engellendi.
  Özel uygulama adlarında Sherpa-ONNX'in belgelenmiş hotword başına puanı
  ve en çok dört BPE yolu kullanılır; normal komutların puanı korunur.
  Yemek/hediye ifadelerinin posta markasına dönüşmemesi için ek karşı
  örnek doğrulaması eklenir. Eşikler veya önceki kabul ölçütleri gevşetilmez.
- İkinci testte 8/9 komut, 3/4 uyandırma ve sıfır yanlış tetikleme
  gözlendi. Özel adlarla birlikte gelen tam uygulama görevleri için yerel
  bağlam puanı kullanılır; konuşma beam 16 olarak sınanır. "Gemiye gel"
  örneği de eklenerek benzer sesli sıradan ifadenin markaya dönüşmemesi
  kontrol edilir. Başarısız ses testi yayın engeli olarak kalır.

### 0.9.7 — Uyandırmadan sonra komutun kaybolması

- Uyandırma algılandığında mikrofonu durdurup komut çözümleyicisini yükleme
  ve asistanın konuşmasının bitmesini bekleme kaldırıldı. Ses kaydı sürerken
  hazırlanan selamlama çalınır; çözümleyici, kayıt alındıktan sonra yüklenir.
- Keyword akışından en fazla 1,2 saniyelik ses önbelleği tutulur; geç uyandırma
  algısında kaydın başı korunur. Bellek içi önbellek kullanımdan sonra boşaltılır.
- Asistanın selamlamasıyla çakışan farklı bir kullanıcı komutu artık otomatik
  atılmaz. Aynı selamlama yankısı elenir; tam selamlama ile başlayan karma
  dökümde yalnız doğrulanan selamlama öneki kaldırılır.
- Ses sentezine “Sabah altıya alarm kur” kontrolü eklendi; ses önbelleği,
  komut ve selamlama ayrımı ile mevcut yönlendirme testleri çalıştırılır.
  Gerçek POCO mikrofonu, farklı yankı ve gürültü koşulları test edilmemiştir.

### 0.9.8 — Toplu uygulama seçimi

- Bildirim uygulamaları, posta bildirimleri ve desteklenen telefon uygulamaları
  seçim pencerelerine tümünü seç / seçimi temizle düğmesi eklendi.
- Düğme ekranda görünmeyenler dahil bütün listedeki öğeleri değiştirir;
  manuel değişiklikler düğme etiketini günceller. Seçimler Kaydet ile
  saklanır, Vazgeç veya pencere kapatma kayıtları değiştirmez.
- Bildirim erişimi Android tarafından ayrıca verilmelidir. Tümünü seçmek
  listede bulunan bankacılık ve diğer hassas uygulamaları da kapsar; uygulama
  seçimleri sonradan tek tek kaldırılabilir. Telefon üzerinde test edilmemiştir.
