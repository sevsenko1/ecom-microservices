# Proje kontrolü (19 Aralık 2026)

PR #29'dan sonra bütün servis kodu, Docker, CI ve ayarlar baştan okundu. Bu dosya gözden kaçanları not eder.
Düzeltilen maddeler `[x]` ile işaretli. Daha önce bilinen eksikler [TODO.md](../TODO.md) dosyasında.

- **Kanıtlandı:** geçici bir testle hata gerçekten üretildi (testler sonra silindi).
- **Koddan:** kodu ya da ayarı okuyarak bulundu, çalıştırılıp denenmedi.

## 1. Önce bunlar: gerçek hatalar

- [x] **Her müşteri Eureka'yı değiştirebiliyor.** (Kanıtlandı)
  - **Sorun:** gateway `/eureka/**` yolunu olduğu gibi Eureka'ya iletiyor ve kural sadece "giriş yapmış olsun"
    (`anyExchange().authenticated()`). `USER` token'ı ile gönderilen `POST /eureka/apps/PRODUCT-SERVICE` ve `DELETE`
    istekleri Eureka'ya ulaştı.
  - **Etkisi:** bir müşteri servis kaydını silebilir ya da kendi adresini `product-service` diye kaydedip istekleri
    üstüne çekebilir.
  - **Çözüm:** iki Eureka rotasını `GatewayConfig`'ten silmek (panel zaten `localhost:8761`'de).
  - **Düzeltildi (23 Aralık 2026):** İki rota silindi; `/eureka/**` artık 404 veriyor.
- [x] **Aynı sepetten iki sipariş çıkabiliyor.** (Kanıtlandı)
  - **Sorun:** `createOrder` sepeti okuyor, siparişi kaydediyor, sepeti en sonda siliyor. Aynı anda gelen iki istek
    (çift tıklama) aynı sepetten 2 sipariş oluşturdu.
  - **Etkisi:** müşteri iki kez sipariş vermiş olur, stok iki kez düşer.
  - **Çözüm:** sepet satırlarını kilitleyerek okumak (`PESSIMISTIC_WRITE`) ya da istekte bir `Idempotency-Key`.
  - **Düzeltildi (23 Aralık 2026):** Sepet kilitlenerek okunuyor; ikinci istek bekliyor ve sepeti boş buluyor. Sipariş sırasında eklenen ürün de artık sepette kalıyor.
- [x] **Sepet kalıcı olarak bozulabiliyor.** (Kanıtlandı)
  - **Sorun:** `(userId, productId)` için benzersizlik kuralı yok. Aynı ürün aynı anda 5 kez eklenince 5 ayrı satır oluştu.
  - **Etkisi:** sonrasında o ürünü eklemek 20 saniye bekleyip başarısız oluyor, silmek ise hata veriyor.
  - **Çözüm:** tabloya benzersiz kısıt, çakışmada tekrar okuyup artırmak.
  - **Düzeltildi (23 Aralık 2026):** Benzersiz kısıt eklendi; ekleme ve artırma tek SQL cümlesi (`ON CONFLICT DO UPDATE`).
- [x] **Sepete eksi adet eklenebiliyor.** (Kanıtlandı)
  - **Sorun:** `quantity: -5` kabul edildi ve sepete -5 olarak yazıldı.
  - **Etkisi:** o satır silinene kadar bütün siparişler reddedilir, üstelik yanlış bir "stok yok" mesajıyla.
  - **Çözüm:** `@Valid` + `@Positive`. Aynı eksik üründe de var: eksi fiyat ya da eksi stokla ürün oluşturulabilir.
  - **Düzeltildi (23 Aralık 2026):** Sepet, ürün ve kayıt istekleri doğrulanıyor; geçersiz istek 400 ve hatalı alanların listesini alıyor.
- [x] **Ürün düzenlemek, satılan stoğu geri getirebiliyor.** (Kanıtlandı)
  - **Sorun:** ürün güncelleme ve silme, ürünü okuyup bütün alanlarıyla geri yazıyor. Arada sipariş gelirse eski stok
    yazılıyor: 10 - 4 = 6 olması gereken stok tekrar 10 oldu.
  - **Etkisi:** stoktan fazla satış bu yoldan hâlâ mümkün. README'deki iddia sadece eşzamanlı siparişler için geçerli.
  - **Çözüm:** `Product`'a `@Version` ya da stoğu ürün güncellemesinden ayırmak.
  - **Düzeltildi (23 Aralık 2026):** Ürün kaydetmek stoğu yazmıyor; stok `PATCH /api/products/{id}/stock` ile artırılıp azaltılıyor.
- [x] **`resource_access` içermeyen token 500 veriyor.** (Kanıtlandı)
  - **Sorun:** `SecurityConfig` bu alanı boş olabilir diye kontrol etmiyor. 403 dönmeli.
  - Aynı yerde rolleri `System.out.println` ile basan satır da kalkmalı.
  - **Düzeltildi (23 Aralık 2026):** Eksik alan "rolü yok" sayılıyor ve 403 dönüyor; `System.out.println` kalktı.

## 2. Eksik özellikler

- [x] **Müşteri siparişlerini göremiyor.** Sadece `POST /api/orders` var; `GET /api/orders` ve `GET /api/orders/{id}` yok.
  Müşterinin en doğal beklentisi ve mülakatta ilk sorulacak eksiklerden biri.
  - **Düzeltildi (24 Aralık 2026):** `GET /api/orders` müşterinin kendi siparişlerini ürünleriyle, en yeniden eskiye listeliyor.
    Liste ayrıntıyı da içerdiği için `GET /api/orders/{id}` eklenmedi.
- [ ] **`createdAt` ve `updatedAt` kullanıcılarda hep boş.** `@CreatedDate` var ama `@EnableMongoAuditing` yok.
  (Test çıktısında görüldü: `createdAt=null`.)
- [ ] **Sipariş, sepete eklendiği andaki fiyatı kullanıyor.** Fiyat sonradan değişirse müşteri eski fiyatı öder. Bu bir
  tercih de olabilir, ama bilerek karar verilmeli. (Koddan)
- [ ] **E-posta Mongo'da değişince Keycloak'ta değişmiyor.** İki kayıt birbirinden ayrışır. (Koddan)
- [ ] **`PRODUCT` rolü nasıl verilir, README'de yazmıyor.** Bu rol olmadan gateway üzerinden ürün eklenemez.

## 3. Dayanıklılık (hepsi koddan)

- [x] **Servisler arası çağrılarda zaman aşımı yok.** product yanıt vermezse order süresiz bekler (`RestClient`),
  user → Keycloak (`RestTemplate`) için de aynı.
  - **Düzeltildi (25 Aralık 2026):** Bağlantı için 2, cevap için 5 saniye (`spring.http.clients`, config server'daki yml dosyalarında).
- [ ] **Stok ayırmada her hata "stok yok" gibi görünüyor.** product 400 dönse bile müşteri 409 alır; hangi ürünün
  yetmediği de söylenmez.
- [x] **Bir servis kapalıyken sepete ekleme 400 dönüyor**, 503 olmalı. Müşteriye "isteğin hatalı" demiş oluyoruz.
  - **Düzeltildi (25 Aralık 2026):** Sepet, sipariş ve kayıt 503 dönüyor; servis Eureka'dan silinmişse de. Sepet 3 kez, yarım saniye arayla deneniyor.
- [x] **Gateway yedek cevabı sadece `GET` için çalışır.** product kapalıyken `POST` istekleri `/fallback/products`
  yolunda 405 alır.
  - **Düzeltildi (25 Aralık 2026):** Yedek cevap bütün metotlar için 503.
- [ ] **Docker'da bütün müşteriler tek rate limit paylaşıyor olabilir.** Anahtar istemci adresi; Docker arkasında herkes
  aynı adresten geliyor görünür. Kullanıcı kimliği daha doğru bir anahtar.
- [ ] **`Order.toString()` sonsuz döngüye giriyor** (`StackOverflowError`, kanıtlandı): `Order` ile `OrderItem`
  birbirini yazdırıyor. Bugün kimse loglamıyor; biri loga yazdığı gün patlar. `@ToString.Exclude` / `@EqualsAndHashCode.Exclude` yeterli.

## 4. Docker, CI ve bağımlılıklar

- [x] **Config server sorunu yarım çözüldü.** `configserver`, `eureka`, `keycloak`, `mongo` ve `zookeeper` için `restart`
  ayarı yok. Stack açıkken bilgisayar kapanırsa sonraki açılışta servisler gelir, bunlar gelmez ve servisler yine sürekli
  yeniden başlar. Hepsine `restart: unless-stopped`.
  - **Düzeltildi (23 Aralık 2026):** Beş servise de `restart: unless-stopped` eklendi.
- [x] **Spring Boot 3.4.4 eski.** Serinin son sürümü 3.4.13 ve 3.4 için ücretsiz destek Aralık 2025'te bitti. Önce
  3.4.13'e, sonra 3.5'e geçilmeli. CI artık bunu güvenle denemeyi sağlıyor. Ayrıca bir serviste Spring Cloud 2024.0.1,
  diğerlerinde 2024.0.0 var.
  - **Düzeltildi (24 Aralık 2026):** Yedi servis de Spring Boot 3.5.16 ve Spring Cloud 2025.0.3 kullanıyor.
- [x] **Spring Boot 4'e geçilmeli.** 3.5'in ücretsiz desteği de Haziran 2026'da bitti. Büyük bir geçiş, ayrı bir PR olmalı.
  - **Düzeltildi (24 Aralık 2026):** Yedi servis de Spring Boot 4.2.1 ve Spring Cloud 2026.0.1 kullanıyor.
- [x] **`RestTemplate` kaldırılacak.** `KeyCloakAdminService` kullanıyor; `RestClient`'a geçmeli, zaman aşımı da o sırada eklenebilir.
  - **Düzeltildi (25 Aralık 2026):** `RestClient` kullanılıyor.
- [ ] **Bağımlılık güncellemelerini takip eden bir şey yok.** Dependabot eklenebilir.
- [ ] **`latest` imajlar.** MongoDB (testlerde de), pgAdmin ve Zipkin sabit sürüme bağlı değil; bir gün hiçbir değişiklik
  yapmadan CI kırılabilir.
- [ ] **Kafka'nın kalıcı volume'u yok.** `docker compose down` okunmamış olayları siler.
- [ ] **`main` korumasız.** CI kırmızıyken de merge edilebiliyor (GitHub ayarı: Settings → Branches).
- [ ] **Keycloak realm'i gevşek:** şifre kuralı yok, kaba kuvvet koruması kapalı.

## 5. Repo temizliği

- [x] `user/.env.example` eski: Windows Mongo adresini (`27017/ecom-user`) gösteriyor. `product` ve `order` için örnek dosya yok.
  - **Düzeltildi (23 Aralık 2026):** Güncellendi; `product` ve `order` için de örnek dosya eklendi.
- [x] `README.pdf` Eylül 2026'dan kalma, eski README'nin kopyası. Silinmeli.
  - **Düzeltildi (23 Aralık 2026):** Silindi.
- [x] `.idea/` repoda ve IntelliJ `compiler.xml`'i sürekli değiştiriyor; her PR'a gürültü giriyor. Git'ten çıkarılabilir.
  - **Düzeltildi (25 Aralık 2026):** Git'ten çıkarıldı; dosyalar bilgisayarda duruyor.
- [x] `realm-export-master.json` ve `realm-export-oauth2-demos.json` projede kullanılmıyor.
  - **Düzeltildi (25 Aralık 2026):** Silindi.
- [ ] README "bulunan her sorun inceleme kaydında" diyor, ama kayıt 4. aşamada bitiyor. Mongo, e-posta tekilliği,
  kayıt hataları (500 → 409/400), rate limit ve CI bölümleri eklenmeli.
- [x] Yorum satırına alınmış `RabbitMQConfiguration` sınıfları (order, notification) ve kullanılmayan `LoggingFilter`.
  - **Düzeltildi (25 Aralık 2026):** Silindi. İş yapmayan RabbitMQ ve Cloud Bus da kaldırıldı; geçişin hikâyesi README'de.
- [ ] Smoke test her çalışmada veritabanına yeni bir sipariş bırakıyor.

## Testlerin görmediği yerler

111 test var ama şunlar test edilmiyor: `KeyCloakAdminService`'in rol verme isteği, `UserController`'ın id ile okuma uçları, gateway
rotalarının çoğu, Kafka olayının
gerçekten gitmesi. 1. bölümdeki hatalar düzeltilirken her birine testi de yazılmalı; çoğu bu yüzden gözden kaçmış.

## İyi durumda olanlar

- `X-User-ID` taklit edilemiyor, rol kuralları testli, portlar sadece bu bilgisayara açık.
- Eşzamanlı siparişlerde stok doğru düşüyor, sipariş kaydı başarısız olursa iade ediliyor.
- Keycloak realm dosyalarında gerçek client secret ya da özel anahtar görünmüyor; `.env` dosyaları repoda yok.
- 7 servis CI'da yeşil, testler compose stack'ine ihtiyaç duymuyor.

## Önerilen sıra

1. **Güvenlik ve küçük işler:** Eureka rotaları, 500 veren token, `restart` ayarları, repo temizliği.
2. **Girdi doğrulama** (`@Valid`): eksi adet ve fiyat, boş kullanıcı adı, bozuk e-posta.
3. **Eşzamanlılık:** çift sipariş, sepet satırları, ürün düzenleme. Stok testiyle aynı konu, mülakat için en değerlisi.
4. **`GET /api/orders`** ve kullanıcının sadece kendi profilini görmesi.
5. **Spring Boot güncellemesi.**
6. **MCP sunucusu.** En az 1 ve 2'den sonra: yapay zekânın kullanacağı uçların sağlam olması gerekir.
