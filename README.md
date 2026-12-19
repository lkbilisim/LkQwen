# Mehir AI Mobil 0.8.0 — asistan çekirdeği

Bağımsız LKQwen mobil projesi; LodosKentHost veya diğer Mehir AI projesi değişmez.

## Ses mimarisi
- Bekleme modunda yalnızca üç kullanıcı örneğiyle oluşturulan akustik sözcük profili değerlendirilir. Vosk, Whisper ve dil modeli, ortam sesini metne çevirmek için çağrılmaz. Özel isim Vosk sözlüğünde bulunmasa da tanıtılabilir.
- Bir defalık, açık kullanıcı katılımlı yerel tanıtım; akustik özellikler uygulama özel alanında saklanır. Ham ses dosyası saklanmaz; profili silme ve ifade değişince yeniden tanıtma seçenekleri vardır. Bu bir ses kimliği doğrulaması değildir; farklı ses ve ortam koşullarında algılama garanti edilmez.
- Kısa uyandırma VAD sonlandırması (~360 ms sessizlik), cepstral özellikler ve sınırlı DTW; en az iki örnekle eşleşme gerekir. Tanıtımın başarısı gerçek cihazda doğrulanmalıdır.
- Uyandıktan sonra mikrofon kayıt durdurulur, "Efendim, seni dinliyorum." yanıtı tamamlanır. Daha sonra konuşma oturumu açılır; 45 saniye sessizlik, bitirme komutu veya kilitlenme ile beklemeye dönülür. Uyandırma ifadesini ve komutu ayrı söyle.
- Konuşma kalitesi için mevcut Vosk, Whisper ve yerel doğal TTS korunur. Kilitli ekranda araç işlemi çalışmaz. Kullanıcı ayarlarından durdurabilir.

## Görev ve rapor mimarisi
- E-posta/posta bildirimleri okuma niyeti genel sohbetten önce sınıflandırılır. Türkçe e-posta yazım varyantları ve "Epostalarımı okul ve bana anlat" ekran hatası için regresyon testi eklendi.
- Gmail posta kutusu bağlıysa gerçek IMAP verisini (isteğe göre Gelen Kutusu veya Önemli klasörü, salt okunur) raporlar; bağlanmamışsa açıkça erişim yok der. Diğer seçili posta uygulamalarında yalnızca Android'in izin verilen bildirim önizlemelerini raporlar; tam posta kutusu olduğunu iddia etmez. Açık Gmail aç + raporla birleşik komutu desteklenir.
- Önerilen öncelikler, gerçek içerikteki açık aciliyet/işlem ifadelerine dayanır. Raporlar kaynak metin, gönderen/uygulama ve tarih bilgisiyle oluşturulur; yapay zekâ serbest metinle posta içeriği uydurmaz. Posta/bildirim raporu yalnız oturum belleğinde gösterilir, kalıcı sohbet veya model bağlamına aktarılmaz.
- Genel telefon görevleri mevcut denetimli Android araçlarına ve izinli görev planlayıcısına gider. Desteklenmeyen ya da belirsiz araçlar açıklama/teyit ister; sohbet kanalı işlem tamamlamaz.
- Q6 modeli, model yedeği, önceki tasarım, izin sınırları ve ARM64 dağıtımı korunur. Gerçek telefon algılama doğruluğu, gecikme ve tüm araçların uçtan uca davranışı fiziksel cihaz testine tabidir.
- CI: akustik profil serileştirme, gürültü/yanlış kalıp, Türkçe sentetik konuşma pozitif/negatif örnekleri, kodda bekleme modu sınırı, komut regresyonu, tüm eski testler, APK doğrulaması ve Android Lint. x86_64 ChromeOS kapsam uyarısı dışında uyarıya izin verilmez.

---

# Mehir AI Mobil 0.7.4 — lint ve performans temizliği

0.7.3 Android lint raporundaki 50 uyarı tek tek ele alındı; herhangi bir lint kuralı topluca kapatılmadı.

- 36 SetTextI18n uyarısı: durum metinleri Android string kaynaklarına ve biçimlendirme parametrelerine taşındı. Türkçe görünüm korunur.
- 4 DrawAllocation + ViewConstructor: ikon geometrileri View oluşturulurken hazırlanır; çizim sırasında Path veya koordinat dizisi oluşturulmaz. Standart View kurucuları eklendi.
- InlinedApi + ObsoleteSdkInt: mikrofon foreground service tipi API 30 ve üstünde kullanılır; minSdk 26 altında kalan erişilemez dal kaldırıldı.
- StaticFieldLeak: ses motorunun sahipliği uygulama nesnesine taşındı; Activity/Service referansı statik alanda tutulmaz.
- UsableSpace: gerçek boş alan StatFs ile okunur, model aktarımında StorageManager ile ayrılabilir alan denetlenir.
- ApplySharedPref: Gmail hesap silme işleminin disk yazımı doğrulanır; kayıt/silme Keystore ve disk işlemleri UI dışında çalışır.
- DataExtractionRules: özel uygulama verileri için Android 12+ bulut yedeği ve cihaz aktarımı açıkça dışlandı. Kullanıcının paylaşılan klasörde oluşturduğu model yedeği değişmez.
- OldTargetApi: derleme ve hedef Android API 36'ya yükseltildi (AGP 8.11.1/Gradle 8.13). minSdk 26, ARM64 modeli ve native motorlar korundu. Android 16 ve üzeri fiziksel cihaz davranış testleri ayrıca gerekir.
- Yeni AGP lint sürümünün işaretlediği 7 TypographyEllipsis bulgusu gerçek üç nokta karakterine (…); iki bağımlılık bulgusu Kotlin stdlib 2.1.20 ve JNA 5.19.1 sürümüne güncellendi. Vosk/JNA ARM64 kitaplıkları APK içeriğinde birlikte doğrulanır.
- ChromeOsAbiSupport: ARM64 telefon dağıtımının kapsamı gereği x86_64 Chromebook sürümü bu APK'da yoktur. Bu platform uyarısı lint raporunda görünür ve saklanır. CI yalnızca bu açık platform kapsamı uyarısını kabul eder; başka her uyarı veya hata yayını engeller. Tüm lint raporu artefakttır.

---

# Mehir AI Mobil 0.7.3 — tam sistem denetimi (son doğrulama)

- 0.7.2 denetimi üzerine harita/web araması ile telefon araması ayrıldı; sözlü yüzde değerleri (elli, altmış, yüz) ses ve parlaklıkta işlenir. Eksik SMS/etkinlik komutlarında doğru örnek istenir.
- Android lint raporundaki 10 hata (Bluetooth ve mikrofon erişim kontrolleri, belge URI izni, minimum API 26 stili, loopback ağ yapılandırması ve isteğe bağlı telefon donanımı) düzeltildi. CI artık lint başarısızsa APK'yı yayınlamaz. Fiziksel cihaz testi gereklidir.

---

# Mehir AI Mobil 0.7.2 — sistem denetimi ve kararlılık

**Bağımsız LKQwen Android projesi.** LodosKentHost veya sunucu Mehir AI / MAA değişmedi. ARM64, Android 8+; POCO M4 Pro Android 13 hedef cihazında fiziksel test hâlâ gerekli.

## Düzeltilenler
- Alarm ve zamanlayıcı: yazılı/sesli Türkçe tam saat, dakika, buçuk, çeyrek kala, göreli süre; belirsiz veya tarih içeren ifadelerden yanlış saat çıkarmak yerine açık saat istenir. Gün seçimi Android Saat uygulamasının desteklediği kapsamla sınırlıdır.
- Telefon araçları: soru, örnek, olumsuz ifade ve dosya metni doğrudan sistem komutuna dönüştürülmez; birden fazla işlem istenirse tek komut istenir. Modelin çıkardığı belirsiz/değişiklik yapan işlemler kullanıcıya doğrulatılır. Açık, doğrudan komutlar mevcut Android izinleriyle çalışır.
- Ses: manuel dikte durumunu ayırma, durdurma sırasında bekleyen çözümlemeyi iptal etme, eski servisin yeni servise müdahalesini azaltma, arka planda bekleyen komutları 15 saniyede geçersiz sayma; kilitli telefonda sadece kilidi açma uyarısı, hiçbir araç komutu çalışmaz. Bağımsız Vosk/Whisper/TTS sistemi korunur; kısa ortam sesi doğrulaması sınırlanır. Kullanılmayan Android sistem konuşma tanıma yolu kaldırıldı.
- Seslendirme: birleşen kelimeler ve parantezli emoji etiketleri temizlenir; takılan ses çıkışı zaman aşımına uğrar ve çevrimdışı cihaz sesi gerektiğinde yedek olarak denenir.
- Model: erken GGUF başlık kontrolü, bilinen boyut ve boş alan denetimi, resmi dosya SHA-256 kontrolü, aynı boyuttaki mevcut yedeğin SHA-256 ile doğrulanması, yeniden adlandırılmış/çakışma isimli yedekleri arama, bozuk Whisper çıkarımını yeniden doğrulama. Manuel seçilen başka GGUF dosyaları resmi model garantisi taşımaz.
- Arayüz: gerçek paket sürümü ve asistan adı, model/izin hata mesajları, bildirim gizliliği. Gmail metin alıntılarında bildirilen karakter seti kullanılır; yaygın doğrulama ve şifre bildirimleri rapordan dışlanır.

## Sistem envanteri
- Yerel 2B Q6_K GGUF + ARM64 llama.cpp CPU sunucusu, yalnız 127.0.0.1 ve rastgele API anahtarı. Model ~1,57 GB ayrı indirme; sohbet, tek görev planı, not bağlamı. 2048 token motor bağlamı; 384 token sohbet yanıtı.
- Vosk Türkçe uyandırma/ilk tanıma; Whisper Base Q5_1 Türkçe doğrulama; Supertonic 3 INT8 + sherpa-onnx doğal Türkçe TTS (10 ses tonu, lisans onayı); Android cihazda çevrimdışı Türkçe ses yedek. Konuşma dönüşümlü ve kesilebilir, gerçek sürekli tam çift yönlü ses garantisi yok. 45 saniye boşta bekleme. Kullanıcı başlatır/durdurur.
- Araçlar: uygulama/oyun açma/listesi, rehber ve eş kısayolu, telefon araması, alarm/zamanlayıcı, cihaz durumu, ses/parlaklık/fener, Wi-Fi/Bluetooth ve diğer sistem ayarları, kamera/dosya seçici, SMS ve takvim taslağı, harita ve tarayıcı araması. Android erişim sınırları geçerlidir: Wi-Fi/Bluetooth gibi bazı işlemler sistem ekranından tamamlanır, SMS gönderimi ve takvim kaydı kullanıcıya aittir.
- Hafıza: uygulama içinde 100 sohbet mesajı ve en fazla 50 elle kaydedilmiş not; dosya metni en fazla 2000 karakter; model yedeği paylaşılan Download/MehirAI. Harici AI API yok. Gmail/arama/model indirme internet gerektirir; bildirim önizlemesi yerel, seçili uygulamalar ve RAM ile sınırlıdır.
- Gmail iki seçeneği: seçili posta uygulamalarının bildirim önizlemeleri (tam posta kutusu değil); isteğe bağlı salt okunur IMAPS Gmail Önemli klasörü, uygulama şifresi Android Keystore ile şifreli. Outlook vb. tam posta kutusu/OAuth entegrasyonu yok. Bildirim izni Android'de kullanıcı onayı gerektirir.
- Derleme: mevcut bağımlılıklar ve model sürümleri korundu. CI saf Java mantık testleri, yerel Türkçe ses üretim smoke testi, Android APK derleme/içerik/imza doğrulaması ve Android lint raporu çalıştırır. Lint raporu ayrı artefakttır; fiziksel cihazda mikrofon, pil, izin, çağrı ve alarm uçtan uca doğrulama henüz yapılmadı. Debug imza devamlılığı ve Play Protect'in sideload bildirim erişimi uyarısı çözülmüş değildir; güvenlik korumasını kapatmayın.

---

# Mehir AI Mobil 0.7.1 — uyandırma ve ses tanıma düzeltmesi

- `Heymehir`, `Hey Mehir`, `hey meh ir` gibi eşdeğer tanımalar kabul edilir. Özel uyandırma sözcüğünü Vosk tanımazsa kısa konuşma yerel Whisper ile doğrulanır; doğrulanmamış ortam konuşması komut değildir. Sesli sohbet içinde de uyandırma ifadesi sohbet modeline gönderilmez.
- `(Gerilim müziği)`, `[Music]` gibi ses etiketleri temizlenir; yalnız ortam sesi algılanırsa model yanıtı üretilmez. İki motor aynı harfleri farklı boşluklarla tanırsa ayrık sözcükler tercih edilir. Birleşik arama hedefi yalnız rehberde eşleşme varsa kullanıcı incelemesine sunulur.
- Sohbet ekranında uyandırma ve gerçek dinleme durumu modelden ayrı görünür. Uyandırmayı ilk kez veya servis durmuşsa bu satırdan etkinleştir. Mobil cihazda tanıma kalitesi ve gecikme fiziksel test gerektirir. Arka plan doğrulaması ek CPU ve pil kullanabilir.

---

# Mehir AI Mobil 0.7.0 — doğal yerel sesli sohbet

LKQwen teknik GitHub projesidir; LodosKentHost / MAA projesinden bağımsız kalır.

- Arayüz, model kartı, ayarlar, konuşma balonları, bildirim başlığı ve varsayılan uyandırma sözcüğünde seçilen asistan adı kullanılır. Android uygulama etiketi Mehir AI ve applicationId eski kurulumlarla uyumluluk için sabittir. Qwen ve Q6 teknik bilgileri yalnız dokümantasyon, gerekli motor/model adresleri, eski yedek uyumluluğu ve lisanslarda saklanır. Model dosyası adı değil, GGUF biçimi ve resmi dosya SHA-256 değeri kontrol edilir. Yeni paylaşılan yedek Download/MehirAI/MehirAI.gguf; önceki konum/dosya ve MehirAI gibi yeniden adlandırılmış dosyalar tanınmaya çalışılır. Android izinleri eski dosyayı gizlerse sistem seçici ile bir kez gösterin.
- Yerel seslendirme: sherpa-onnx 2.0.4 ARM64 via official pinned AAR, Supertonic 3 INT8 Turkish language model (128.8 MB archive; 24 kHz; 10 built-in styles) pinned release SHA-256. CPU 3 threads, 8 generation steps, output in Turkish; one shared engine, greeting cached when prewarmed, synthesis sentence by sentence. No voice samples are uploaded. User can preview voice styles. Device offline Turkish Android TTS is a fallback. SpeechText normalizes emoji, Markdown, links, times, dates, percentages and numbers, leaving on-screen message unchanged.
- Supertonic 3 model is OpenRAIL-M (Supertone Inc.); model files are upstream INT8 converted by sherpa-onnx. Both original license and usage restriction notice are packaged. Neural speech enabled after one-time user acceptance of model usage terms including paragraph 5 and Attachment A. Fallback Android speech remains available without acceptance. Engine Apache-2.0: https://github.com/k2-fsa/sherpa-onnx/tree/v2.0.4 ; model: https://huggingface.co/Supertone/supertonic-3 ; model asset: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models .
- After a standalone wake phrase, speak "Efendim, seni dinliyorum." and open a continuous dialogue. Manual microphone (auto-send on) also opens dialogue. Follow-up speech is recognized without repeated wake, with 1.3-second end-of-speech silence and up to 35-second utterances; 45-second inactive timeout, "sohbeti bitir", mic or persistent-notification stop. No tool executes on a locked phone. When another app comes to foreground after a command, continuous collection stops; wake remains optional. Android default assistant role allows attempting activity presentation. No ambient audio files are retained.
- Echo cancellation where supported, playback interruption from detected non-echo speech; reliable explicit stop words also supported. For safety, utterances overlapping loudspeaker playback are not executed as phone commands: output stops and user can continue/repeat cleanly. This is a turn-based conversational architecture with interruption, not guaranteed full-duplex. Echo cancellation and real latency require physical device test. During generation "dur" can cancel the active task. Whisper timeout scales with utterance length; existing Vosk fallback maintained. Mic-off privacy indicator is not suppressed.
- Models: existing Qwen3.5-2B Q6_K unchanged, whisper.cpp Base Q5_1, Turkish Vosk and Supertonic 3 INT8. The three speech models are bundled in the APK; Qwen remains a separate GGUF. CPU memory/thermal/battery, actual speaker/microphone echo cancellation and Android assistant foreground behavior need target device testing. Multi-action model planner is still constrained to one validated command; arbitrary multi-step automation is not claimed.
- CI verifies source unit tests, model archive and AAR SHA-256, real Turkish PCM generation on Linux CPU, APK contents and signature. This does not substitute for target Android tests. Existing Play Protect notification listener warning and signing-key continuity are unresolved; do not disable Play Protect. Preserve model and data before any uninstall.

---

# Mehir AI Mobil 0.6.1 (LKQwen) — ses ve alarm düzeltmesi

- Uyandırma beklerken normal ortam konuşması için AudioRecord durdurulup yeniden başlatılmaz. Geçerli veya olası uyandırma ve manuel komut işlenirken kısa duraklama normaldir; Android mikrofon gizlilik göstergesi gizlenmez.
- Vosk olası bir selamlama algıladığı halde tam uyandırma sözcüğünü tanımadıysa Whisper yerel doğrulaması yapılır. Yalnız doğrulanmış uyandırma komutu çalıştırılır; Hey/Ey yazım farkı, işaretler ve Türkçe karakterler desteklenir. Özel adın gerçek cihazdaki doğruluğu hâlâ test gerektirir.
- Uyandırma yoluyla gelen komutlar otomatik gönderilir; mikrofon düğmesine ait otomatik gönderme tercihi ayrı kalır. Komut için 11 saniye beklenir, Whisper 20 saniye sonunda Vosk sonucuna döner. Durum mesajları dinleme/doğrulama/çözümleme aşamalarını belirtir.
- Türkçe alarm saati ayrıştırıcısı yazıyla ve ekli saatlerle (yediye, sekize, dörde, yirmi üçe) çalışır; otomatik testler eklendi. Android Saat uygulamasındaki gerçek alarmın kurulduğu fiziksel cihazda doğrulanmalıdır.
- Arayüz, Q6 modeli, izinler, uygulama kimliği ve diğer araçlar korunur. Play Protect bildirim erişimi engeli ve kalıcı APK imzalama bu yamanın kapsamı dışındadır; güvenlik korumasını kapatmak önerilmez.

---

# Mehir AI Mobil 0.6.0 (LKQwen)
 
Görünen uygulama ve varsayılan asistan adı Mehir AI; teknik proje adı, GitHub deposu, Android applicationId ve kalıcı Q6 model yolu LKQwen olarak kalır. LodosKentHost/MAA ana Mehir AI'dan tamamen bağımsızdır.

## Yeni motorlar ve entegrasyonlar
- Whisper.cpp v1.8.3 ARM64 CLI, resmi çok dilli Whisper Base Q5_1 (59,7 MB, sabit SHA-256); Türkçe komutları telefonda çözümler. Vosk Android 0.3.75 + resmi küçük Türkçe model v0.3 (yaklaşık 35 MB arşiv) uyandırma algılayıcısı ve Whisper başarısız olursa yerel STT yedeğidir. Ses modelleri APK içinde; ilk kullanımda özel depoya açılır. İsteğe bağlı Android çevrimdışı Türkçe TTS kullanılır.
- Adaptif enerji tabanlı VAD, kısa ön-tampon, konuşma bitişi algılama, destek varsa Android NoiseSuppressor ve AGC. Ham ortam sesi kaydedilmez; yalnız komutun geçici WAV dosyası Whisper işleminden sonra silinir. Vosk uyandırma ifadesi tanıması yalnız yerel; özel isim doğruluğu model sözlüğüne bağlı, fiziksel test gerekli.
- Ayarlarda sesle uyandırma aç/kapat ve özel kelime (varsayılan Hey Mehir); asistan adı değişince özel kelime ayrıca tanımlanmamışsa güncellenir. Kullanıcı başlatmalı mikrofon foreground service, sürekli bildirim ile kapatma. Default Android assistant rolü için VoiceInteractionService/session; üçüncü taraf ASR istemcileri desteklenmez. Kilit açıkken asistan seçiliyse komutla oturum başlatmayı dener; değilse bildirimden Mehir AI açılır. Kilitli ekranda komut otomatik yürütülmez. Üretici pil/arka plan kısıtları ve kesintisiz ekran kapalı uyandırma fiziksel cihazda test edilmeli. Pil ve RAM için VAD, yalnız kısa komutta Whisper işlemi, Qwen yalnız görev/sohbet gerektiğinde; TTS/işlem sırasında uyandırma bastırılır.
- İlk kurulum ve izin yönetimi: kullanıcı mikrofon, rehber, arama, kamera/fener, Bluetooth ve bildirim izinlerini seçer. Varsayılan asistan ve bildirim erişimi ayrı Android onayıdır. Önceki arama, alarm, uygulama, cihaz kontrolleri, model yedeği ve tasarım korunur.
- Genel posta/bildirim motoru: Gmail, Outlook, Yahoo, Proton Mail, Samsung Email, Thunderbird ve diğer seçilen mevcut uygulamaların bildirim önizlemeleri. İzin sonrası kullanıcı seçili uygulama listelerini düzenler. Son 100 önizleme RAM'de tutulur; oturum sona ererse geçmiş silinir. Tam posta kutusu değildir; bildirimi gizli/kapalı iletiler görünmez. Raporlama yerel Qwen ile, ham metin sohbet geçmişine yazılmaz, bildirim içindeki talimatlar yürütülmez. Bildirim yetkisi kapatılabilir ve önizlemeler temizlenebilir. Gmail için önceki isteğe bağlı uygulama şifresi ile salt okunur posta kutusu bağlantısı ayrı tutulur. Google/Microsoft OAuth istemci kayıtları sağlanmadığı için tüm sağlayıcıların tam posta kutusu yetkilendirmesi henüz eklenmedi. Normal hesap şifresi istenmez.
- Mehir AI Q6/K model çalışma ve paylaşılan model yedeği korunur. Android sistem ve uygulama izin sınırları, belirsiz model planı için hedef teyidi devam eder.

## Derleme ve limitler
GitHub Actions yerel planlama, uyandırma metin eşleştirme, ARM64 motor, model varlığı, Whisper SHA-256, Vosk ZIP bütünlüğü, APK arşivi ve imza kontrolü yapar. Bu gerçek Android donanım testi değildir. Vosk sağlayıcısı bu model için yayınlanmış SHA-256 sunmadığından resmi HTTPS kaynağı, ZIP doğrulaması ve derlemede kaydedilen SHA kullanılır. Mehir AI ana sunucu projesiyle bağlantı kurulmaz. Debug imzası önceki sürümden farklı olabilir; kaldırmadan önce paylaşılan Q6 yedeğini koruyun.
 
---
 
# LK Qwen 0.5.0 — Kişisel telefon asistanı (Q6)

Mevcut lacivert arayüz ile Qwen3.5 2B Q6_K (llama.cpp ARM64) korunur. Mehir AI bağımsızdır; hiçbir harici AI API kullanılmaz.

### Asistan
- Ayarlar > Asistanın adı: 1–32 karakter. Başlık, sohbet yanıtı, model kimliği ve alarm etiketi kişiselleşir. İsmiyle başlayan doğrudan komutları da kabul eder.
- Ayarlar > Varsayılan telefon asistanı: destekleyen Android cihazlarda kullanıcı onayıyla Assistant rolü seçilebilir. Uygulama ASSIST çağrısına yanıt verir; sürekli dinleme yoktur.
- Sık kullanılan açık komutlar model olmadan Android araçlarına yönlendirilir. Diğer komutlar Qwen ile yerel, izinli tek-komut planlayıcısına aktarılır. Modelin doğrulanmamış arama/alarm/e-posta/harici metin gibi planlarında detay onayı kalır. Asistan rastgele kod çalıştırmaz.
- Facebook, Instagram, WhatsApp, yüklü oyunlar dahil başlatıcıya kayıtlı uygulamalar adıyla açılır; benzer adlarda seçim gösterilir. “Uygulamalarımı göster” / “Oyunlarımı göster” (oyun sınıflandırması Android etiketine bağlı).
- Telefon rehberi ve tanımlı eş araması, alarm ve her gün/hafta içi/hafta sonu tekrarlayan alarm, zamanlayıcı, cihaz durumu, Gmail önemli e-posta raporu, notlar ve yerel sesli komutlar korunur.
- “Fener aç/kapat”, “Ses %50”, “Parlaklığı %60 yap” (ilk sistem izni gerekir), “Kamera aç”, “Video çek”, “Alarmları göster”, “SMS yaz: numara | metin”, “Etkinlik ekle: başlık”, “Haritada ara: yer”.
- Wi-Fi aç/kapat Android 10+ sistem panelinden; Bluetooth aç Android 13+ sistem onay ekranından; kapatma ve cihaz bağlama/ eşleştirme sistem ayarlarından yapılır. Eşleştirilmiş Bluetooth cihazları ve radyo durumu okunabilir. Mobil veri, uçak modu, hotspot, konum, rahatsız etme, pil, depolama, bildirim ayarları ilgili Android panellerine yönlendirilir. Root veya erişilebilirlik otomasyonu kullanılmaz; Android izinleri ve uygulama sandbox sınırları korunur.
- Gmail raporunda Google uygulama şifresi ve internet gerekir; model özeti yereldir. SMS/etkinlik taslakları gönderilmez/kaydedilmez; kullanıcı ilgili sistem uygulamasında tamamlar.

### Modelin kalıcı saklanması
- Android 10+ resmi Q6 indirmesinden veya daha önce kurulmuş resmi Q6 çalışma kopyasından `Download/LKQwen/Qwen3.5-2B-Q6_K.gguf` konumunda paylaşılan yedek oluşturulur. Modelin uygulama çalışma kopyası ve yedeği toplam ~3,14 GB yer tutar.
- Uygulama kendi yedeğini Android depolama yetkileriyle görebiliyorsa eksik modeli SHA-256 doğrulayarak otomatik geri yükler. Yeniden kurulumda Android eski uygulamadan kalan dosya yetkisini kaldırabilir. Bu durumda GGUF seç / geri yükle ile İndirilenler > LKQwen dosyasını bir defa seç, internetten indirme gerekmez. Özel model zaten seçilen orijinal dosyasında kalır; Ayarlar > Kalıcı model yedeği ile ayrıca dışa aktarılabilir.
- Daha önceki APK'daki model yalnız uygulamanın özel alanındaysa eski APK'yı kaldırmadan önce veriyi koruman gerekir. Android debug imzası farklı olabilir. Bu sürümde paylaşılan yedek oluştuktan sonra gelecekteki kaldırma/kurulumlarda GGUF korunur.
- Android 9 ve öncesi için yedeği sistem dosya seçicisiyle elle kaydet.
- CI doğal dil yönlendirme doğrulamaları ve APK imza/ZIP kontrolü yapar; gerçek telefon/Android OEM davranışı ayrıca test edilmelidir.

---

# LK Qwen 0.4.0 — Telefon Asistanı (Q6)

## Bu sürüm
- Qwen3.5 2B Q6_K ve mevcut lacivert arayüz korunur. Yerel sohbet harici AI API'lerine gönderilmez. Mehir projesinden bağımsızdır.
- Telefon: “Karımı ara”, “Eşimi ara”, “Ara: Ahmet”. İlk kullanımda Android izinleri ve eşin kişi/telefon seçimi gerekir. Aynı isimli kişilerde seçim yapılır. Açık telefon komutları ayrı bir onay penceresi açmadan Android Telefon uygulamasına iletilir.
- Alarm: “07:30'a alarm kur”, “Sabah 7 buçukta beni uyandır”. Android Saat uygulaması bir sonraki karşılık gelen zamanı planlar; alarmın etkin olduğunu Saat uygulamasından kontrol edin. Tekrarlayan veya bir sonraki zamandan farklı gün desteği bu sürümde yoktur.
- Mikrofon: tanınan sesli komut varsayılan olarak otomatik gönderilir (Ayarlar bölümünden kapatılabilir). Android'in tanıma hizmeti kullanılır; çevrimdışı Türkçe desteği cihazın hizmetine bağlıdır.
- Gmail: “Önemli mailleri bana raporla”, “Gmail'i aç, önemli mailleri raporla”. Ayarlar > Gmail bağlantısı: Google hesabında iki adımlı doğrulama ve 16 karakterli uygulama şifresi gerekir. Normal hesap şifresi kullanılmaz. Google OAuth henüz yoktur. Uygulama şifreleri bazı hesaplarda kullanılamaz. Bağlantı bilgisi AndroidKeyStore AES-GCM ile şifrelenir, yedeklenmez. IMAP/TLS ile Gmail'in Önemli klasöründen son 30 ileti taranır, okunmamışlar öncelikli ve en fazla 6 ileti raporlanır. Model kuruluysa yerel Qwen ile özetlenir, posta içeriği sohbet geçmişine yazılmaz. E-posta göndermeme, silmeme ve okundu işaretlememe ilkesi uygulanır. Gmail raporu internet ister. Bu erişimi Ayarlar'dan kaldırabilir ve Google hesabından uygulama şifresini iptal edebilirsin. JavaMail for Android 1.6.8 (EPL-2.0 / GPL-2.0 with Classpath Exception); paket içi lisans bildirimi korunur.
- Açık uygulama açma/zamanlayıcı/ayar komutları doğrudan çalışır. Belirsiz, model tarafından planlanmış görevlerde ve silme gibi işlemlerde onay korunur.

Android cihaz testi: ilk kurulumda arama, alarm ve Gmail işlevlerini ayrı ayrı doğrulayın; GitHub Actions APK derlemesi fiziksel cihaz doğrulaması değildir.

---

# LK Qwen – Android Assistant 0.3.0 UI · Q6

LK Bilişim, bağımsız Android projesi. Mehir ve LodosKentHost ile bağlantısı yoktur.

## Tasarım
OpenJarvis'in yerel çıkarım / hafıza yaklaşımı ile Ultron'un sesli asistan / cihaz araçları yaklaşımından esinlenen Android'e özgü Java uygulaması. Bu iki masaüstü projesi doğrudan paketlenmemiştir. Python, Ollama, bulut AI API anahtarı, root veya Accessibility Service gerekmez.

- Qwen3.5-2B Q6_K (1,57 GB), sabit model URL ve SHA-256; model bir kez indirilir veya GGUF aktarılır.
- NDK ARM64 llama.cpp b12249; yalnızca loopback (127.0.0.1), oturuma özel API anahtarı. CPU, 2048 bağlam, 4 çıkarım iş parçacığı, 384 yanıt tokeni; GPU kapalı.
- Yerel sohbet, en son 100 mesaj ve açıkça kaydedilen 50 not. Son notların 500 karakterlik bağlamı modele verilir.
- Qwen görev planlayıcı: `Görev: YouTube'u açabilir misin?` gibi doğal dilde istekleri tek bir izinli araç komutuna dönüştürür. Öneri kullanıcıya gösterilir ve ayrıca onay alınır.
- Doğrudan kullanıcı komutlarına göre çalışan hata toleranslı telefon araçları; model çıktısı doğrudan çalıştırılmaz; planlanan araçlar izin listesine ve kullanıcı onayına tabidir.
- Android 12+ cihazlarda destek varsa mikrofon üzerinden cihaz içi Türkçe ses tanıma; buluta geri dönüş yok. Ses paketi yoksa yazılı sohbet.
- İsteğe bağlı Android çevrimdışı Türkçe metin okuma (uygun ses cihazda kurulu olmalı).
- Text dosyası seçicisi ile ilk 2000 karakteri kullanıcı onayından önce sohbet alanına alıp özetleme.
- Telefon/RAM/pil bilgisi, tarih/saat, uygulama açma, ayarlara geçme, web araması ve saat uygulamasında zamanlayıcı. Dış uygulama açan işlemler kullanıcı onayı ister. Web araması yalnızca tarayıcıya yönlendirir, web içeriğini model henüz okumaz.
- Bu prototipte arka planda sesle uyandırma, bağımsız browser agent, tam cihaz kontrolü, kamera analizi, çok ajanlı otomasyon ve bildirim tabanlı görev izleyicisi yoktur.

## Arayüz (0.3.0)
Kullanıcının onayladığı LK Qwen tasarımına göre özgün lacivert ve elektrik mavisi arayüz; referanstaki LK amblemi ve küre, gerçek Android bileşenleriyle birleştirildi. Model kartı ve ilerleme göstergesi, ilk açılış ekranı, sohbet balonları, ek/dikte/gönder/durdur alanı, dört çalışan sekme (Sohbet, Araçlar, Hafıza ve Ayarlar). Asistan komutları, notlar, mikrofon, yerel ses ve GGUF içe aktarma korunmuştur. Boyutlar ekran genişliği ve klavyeye göre uyarlanır.

## Deneme
`yardım`, `telefon durumu`, `saat kaç`, `YouTube aç`, `ayarlar aç`, `web ara: Bursa hava durumu`, `5 dakika zamanlayıcı`, `hatırla: Favori renk mavi`, `notlarım`.

Araçlar model olmadan da çalışır. İlk sohbet öncesi model indirilmelidir. POCO M4 Pro (6 GB fiziksel RAM, Android 13, ARM64) ilk hedef profildir; fiziksel cihazda henüz yükleme ve hız testi yapılmadı.

## APK
[Releases](https://github.com/lkbilisim/LkQwen/releases) → v0.3.0-ui-q6 → LKQwen-0.3.0-ui-q6.apk. Ayrıca [Actions](https://github.com/lkbilisim/LkQwen/actions) başarılı derlemelerinin LKQwen-UI-Q6-Android-ARM64 çıktısında APK ve SHA256SUMS.txt.

Debug imzaları derlemeler arasında değişebilir. Mevcut APK üzerinde güncelleme imza uyuşmazlığı verirse önce sohbet/not ve model dosyasını koruma ihtiyacını değerlendirin; kaldırınca uygulama özel verileri silinir. Kalıcı yayın anahtarı ayrı yapılandırılmalıdır. Model kurulum APK'sına gömülmemiştir. Q6 ayrı dosya alanında saklanır; önceki Q4 modeli otomatik kullanılmaz veya silinmez. Manuel GGUF içe aktarımı korunur; doğrulanan varsayılan Q6 dışındaki modeller 'İçe aktarılan GGUF' olarak gösterilir.

Motor: [llama.cpp b12249](https://github.com/ggml-org/llama.cpp/releases/tag/b12249) (MIT; motorun lisansı APK varlıklarında).
Model: [Unsloth Qwen3.5-2B GGUF](https://huggingface.co/unsloth/Qwen3.5-2B-GGUF); model deposunun lisans koşulları geçerlidir.
Tasarım referansları: [OpenJarvis](https://github.com/open-jarvis/OpenJarvis), [Ultron Assistant](https://github.com/Shae1234567/ultron-assistant). Bu projelerden kaynak dosya kopyalanmadı.
