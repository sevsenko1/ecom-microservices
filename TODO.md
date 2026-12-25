# Yapılacaklar

> 19 Aralık 2026 kontrolünde bulunan yeni maddeler (6'sı gerçek hata) burada: [docs/proje-kontrolu.md](docs/proje-kontrolu.md). Önce onlara bak.

## Öncelik 1: Güvenlik ve doğruluk (gerçek hatalar)

- [x] **Kullanıcı kimliği istemciden geliyor.** Sepet ve sipariş uçları `X-User-ID` başlığına güveniyor; herkes başka birinin sepetine ekleyip onun adına sipariş verebilir. Kullanıcı kimliği JWT'den (`sub`) alınmalı: gateway token'dan okuyup başlığı kendisi eklemeli, istemcinin gönderdiği başlığı silmeli.
- [x] **Sepette fiyat sabit 1000.00.** `CartService` ürünün gerçek fiyatını kullanmıyor; sipariş toplamı yanlış hesaplanıyor (`productResponse.getPrice()` kullanılmalı, toplam `fiyat × adet` olmalı).
- [x] **Stok düşmüyor.** Sipariş verilirken stok tek bir SQL cümlesiyle ayrılıyor; yetmezse sipariş 409 ile reddediliyor, sipariş kaydedilemezse stok geri veriliyor. Ayrıntılar `docs/inceleme-kaydi.md` 4. aşamada.
- [x] **Her `USER` ürün ekleyip silebiliyor.** Ürün okuma `USER` ve `PRODUCT` rolüne, ekleme/güncelleme/silme sadece `PRODUCT` rolüne açık. `/api/cart/**` artık `ORDER`/`USER` istiyor.
- [x] **Actuator her şeyi açıyor.** Servisler sadece `health`, `info`, `prometheus`; gateway `health`, `info`; config server `health`, `info`, `busrefresh` açıyor. Gateway'in `/actuator/health` ucu token istemiyor, detayları ise sadece token ile görünüyor.
- [x] **Keycloak admin şifresi YAML'da.** `KEYCLOAK_ADMIN_USERNAME` / `KEYCLOAK_ADMIN_PASSWORD` ortam değişkenlerine (`user/.env`) taşındı.
- [ ] **Keycloak admin şifresini değiştir.** Eski şifre git geçmişinde duruyor ve çok kısa (4 karakter). Keycloak'ta `ecom-app` realm'indeki admin kullanıcısının şifresini değiştir, `user/.env`'yi güncelle.
- [x] **Her `USER` tüm kullanıcıları görüp güncelleyebiliyor.** `GET /api/users` herkesin bilgisini listeliyor, `PUT /api/users/{id}` başkasının profilini değiştirebiliyor. Kullanıcı sadece kendi profiline (`/api/users/me`, kimlik JWT'den) erişmeli; listeleme yönetici rolüne kalmalı. **Yapıldı (24 Aralık 2026):** `/api/users/me` eklendi; listeleme ve id ile erişim gateway'de herkese kapalı (yönetici rolü henüz yok).
- [x] **Kullanıcı kaydında yarım kalma.** Keycloak'ta kullanıcı oluşup Mongo'ya kayıt başarısız olursa (aynı e-posta artık baştan reddediliyor, ama ör. Mongo kapalıysa) Keycloak'ta sahipsiz kullanıcı kalıyor; geri alma (compensation) yok. **Yapıldı (25 Aralık 2026):** rol verme ya da profil kaydı başarısız olursa Keycloak hesabı siliniyor; silme de başarısız olursa hesabın id'si loga yazılıyor.
- [x] **Servis portları dışarı açık.** Docker'daki bütün portlar artık `127.0.0.1`'e bağlı; ağdaki başka cihazlar ulaşamıyor.
- [x] **E-posta tekilliği (Mongo).** Index artık oluşuyor (`auto-index-creation`), kayıt e-postayı Keycloak'tan önce kontrol ediyor, alınmış e-posta 409 dönüyor.
- [ ] **Servisler gateway'e körü körüne güveniyor.** Bu bilgisayardan doğrudan order'a (8083) giden biri `X-User-ID`'yi hâlâ kendisi yazabilir. Kalıcı çözüm: servisler de JWT doğrulasın (ya da Docker'da servis portları hiç yayımlanmasın).
- [x] **Mongo'yu toparla.** İki ayrı Mongo var: IntelliJ modunda Windows'taki MongoDB (`ecom-user`: 5 kullanıcı, sadece 1'inde `keycloakId`), Docker'da ayrı bir konteyner. Tek kaynağa (Docker Mongo) geçilmeli, `ecom-user` verisi `mongodump`/`mongorestore` ile taşınmalı, Keycloak id'si olmayan eski kullanıcılar silinmeli ya da eşlenmeli. Keycloak'ta olup Mongo'da profili olmayan kullanıcılar için ilk girişte profil otomatik oluşturulabilir.
  **Karar (17 Aralık 2026):** testlerden sonra, CI'dan önce yapılacak. Windows'taki veri taşınmayacak
  (çoğu Keycloak id'si olmayan eski kayıt): önce `mongodump` ile yedeklenecek, IntelliJ modu da Docker
  Mongo'ya (27018) bağlanacak, veri Postman'den kayıt endpoint'i ile yeniden oluşturulacak ve istekler
  repoya Postman Collection olarak eklenecek.
  **Yapıldı (19 Aralık 2026):** yedek `C:\Users\sevke\mongo-backups\2026-12-19`; Docker Mongo'ya kalıcı volume (`mongo_data`) eklendi.
- [x] **Kayıt olmak için giriş gerekiyor.** Gateway `/api/users/**` için `USER` rolü istiyor, yani yeni biri gateway üzerinden kayıt olamıyor. `POST /api/users` herkese açılmalı. **Yapıldı (25 Aralık 2026).**
- [ ] **Kayıt ucu kötüye kullanıma açık.** İstek sınırı ve e-posta doğrulaması yok; bir bot çok sayıda hesap açabilir.

## Öncelik 2: Kod kalitesi

- [x] **Testler.** Unit, web katmanı ve Testcontainers ile entegrasyon testleri yazılıyor; plan ve kayıt `docs/test-plani.md` dosyasında.
- [x] **Girdi doğrulama.** (23 Aralık 2026) DTO'lara `@Valid` + `@NotBlank`, `@Positive` vb.; hatalar için `@RestControllerAdvice` ile tek tip hata cevabı (`ProblemDetail`).
- [x] `ProductRequest` DTO'sunun içinde `ProductService` alanı vardı; silindi.
- [x] `GET /api/products/{id}` sayı olmayan id'de 500 veriyor (`Long.valueOf`); `@PathVariable Long id` olmalı. **Yapıldı (25 Aralık 2026):** 400 dönüyor.
- [x] Sepet `@Retry` 5 × 5 sn her hatada (404 dahil) tekrar deniyor; sadece geçici hatalarda denemeli. **Yapıldı (25 Aralık 2026):** Sadece ulaşılamayan ya da 5xx dönen servis için, 3 kez, yarım saniye arayla.
- [ ] Gateway rate limiter anahtarı `getHostName()` (ters DNS sorgusu, yavaş) — `getHostAddress()` ya da kullanıcı kimliği olmalı. (Sınır 19 Aralık 2026'da saniyede 1'den 10'a çıkarıldı.)
- [x] Kurs kalıntıları: `JWTAuthFilter` (kullanılmıyor), `/api/products/simulate`, `UserController`'daki her seviyeden log satırları, yorum satırındaki eski kodlar. **Yapıldı (25 Aralık 2026):** Silindi; iş yapmayan RabbitMQ ve Cloud Bus da kaldırıldı.
- [ ] `OrderCreatedEvent` ve DTO'lar servisler arasında kopyalanmış; ortak bir sözleşme modülü ya da en azından sürümlü şema.
- [ ] Sipariş kaydı ile Kafka'ya olay gönderimi aynı işlemde değil; servis arada çökerse olay kaybolur (Transactional Outbox deseni).
- [ ] Stok ayırtma senkron HTTP ile yapılıyor; iade de başarısız olursa stok elle düzeltilmeli, zaman aşımında stoğun düşülüp düşülmediği bilinmiyor. İleride olay tabanlı saga (Kafka) ile değiştirilebilir.
- [ ] Sipariş iptali yok; eklenirse stoğu `/api/products/stock/release` ile geri vermeli.
- [ ] Veritabanı şeması `ddl-auto: update` ile yönetiliyor; Flyway/Liquibase migration'larına geçilmeli.

## Öncelik 3: Altyapı ve Docker

- [ ] İmajları küçült (630–860 MB): daha küçük JRE tabanı ya da `jlink` ile özel JRE.
- [ ] Kafka'yı Zookeeper'sız KRaft moduna geçir (`NodeExists` hatası tamamen ortadan kalkar).
- [ ] GitHub Actions: her PR'da build + test çalışıyor (`.github/workflows/ci.yml`); Docker imajı kaldı.

## Öncelik 4: Dokümantasyon

- [x] README baştan yazıldı (19 Aralık 2026): mimari diyagramı, ilk kurulum, Postman akışı, testler.
- [x] OpenAPI/Swagger (springdoc) ile API dokümantasyonu. **Yapıldı (25 Aralık 2026):** `/swagger-ui.html`, gateway üzerinde.
- [x] MCP server: akış diyagramı ve kararlar `docs/mcp-server.md` dosyasında (25 Aralık 2026).
- [ ] **En sonda: proje dosyası.** Bütün sistemi baştan sona anlatan, diyagramlı bir belge (mimari, kayıt, sipariş, güvenlik ve MCP akışları, kararların nedeni). İş başvurularında proje dosyası istendiğinde verilebilmeli.
- [ ] MCP server token'ı olduğu gibi iletiyor; doğrusu Keycloak token exchange.
