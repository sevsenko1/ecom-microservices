# Yapılacaklar

## Öncelik 1: Güvenlik ve doğruluk (gerçek hatalar)

- [x] **Kullanıcı kimliği istemciden geliyor.** Sepet ve sipariş uçları `X-User-ID` başlığına güveniyor; herkes başka birinin sepetine ekleyip onun adına sipariş verebilir. Kullanıcı kimliği JWT'den (`sub`) alınmalı: gateway token'dan okuyup başlığı kendisi eklemeli, istemcinin gönderdiği başlığı silmeli.
- [x] **Sepette fiyat sabit 1000.00.** `CartService` ürünün gerçek fiyatını kullanmıyor; sipariş toplamı yanlış hesaplanıyor (`productResponse.getPrice()` kullanılmalı, toplam `fiyat × adet` olmalı).
- [ ] **Stok düşmüyor.** Sipariş verildiğinde ürün stoğu azalmıyor, sipariş anında stok yeniden kontrol edilmiyor.
- [ ] **Her `USER` ürün ekleyip silebiliyor.** Gateway'de ürün uçlarının hepsi `PRODUCT` veya `USER` rolüne açık; yazma işlemleri (POST/PUT/DELETE) sadece admin rolüne açılmalı. `/api/cart/**` hiçbir kurala uymuyor.
- [ ] **Actuator her şeyi açıyor.** Tüm servislerde `exposure.include: "*"`; `/actuator/env` ve `/actuator/heapdump` şifreleri sızdırabilir. Sadece `health`, `info`, `prometheus` açık kalmalı.
- [ ] **Keycloak admin şifresi YAML'da.** `user-service.yml` içindeki `keycloak.admin.username/password` ortam değişkenine (`.env`) taşınmalı.
- [ ] **Kullanıcı kaydında yarım kalma.** Keycloak'ta kullanıcı oluşup Mongo'ya kayıt başarısız olursa (ör. aynı e-posta) Keycloak'ta sahipsiz kullanıcı kalıyor; geri alma (compensation) yok.

- [ ] **Servis portları dışarı açık.** Gateway artık `X-User-ID`'yi JWT'den koyuyor, ama Docker'da order (8083), user (8082) ve product (8081) portları da host'a açık; biri doğrudan servise giderse başlığı yine kendisi yazabilir. Docker'da sadece gateway'in portu açık olmalı (ya da servisler de JWT doğrulamalı).
- [ ] **Keycloak id'si olmayan eski kullanıcılar.** Windows'taki Mongo'da (`ecom-user`) 5 kullanıcıdan sadece 1'inde `keycloakId` var; diğerleri sipariş veremez. Ya silinmeli ya Keycloak'taki karşılıklarıyla eşlenmeli.

## Öncelik 2: Kod kalitesi

- [ ] **Hiç test yok.** Servis katmanı için birim testleri; repository ve uçtan uca akış için Testcontainers ile entegrasyon testleri.
- [ ] **Girdi doğrulama yok.** DTO'lara `@Valid` + `@NotBlank`, `@Positive` vb.; hatalar için `@RestControllerAdvice` ile tek tip hata cevabı (`ProblemDetail`).
- [ ] `ProductRequest` DTO'sunun içinde `ProductService` alanı var; silinmeli.
- [ ] `GET /api/products/{id}` sayı olmayan id'de 500 veriyor (`Long.valueOf`); `@PathVariable Long id` olmalı.
- [ ] Sepet `@Retry` 5 × 5 sn her hatada (404 dahil) tekrar deniyor; sadece geçici hatalarda denemeli. `attempt` sayacı thread-safe değil.
- [ ] Gateway rate limiter anahtarı `getHostName()` (ters DNS sorgusu, yavaş) — `getHostAddress()` ya da kullanıcı kimliği olmalı. Saniyede 1 istek çok düşük.
- [ ] Kurs kalıntıları: `JWTAuthFilter` (kullanılmıyor), `/api/products/simulate`, `UserController`'daki her seviyeden log satırları, yorum satırındaki eski kodlar.
- [ ] `OrderCreatedEvent` ve DTO'lar servisler arasında kopyalanmış; ortak bir sözleşme modülü ya da en azından sürümlü şema.
- [ ] Sipariş kaydı ile Kafka'ya olay gönderimi aynı işlemde değil; servis arada çökerse olay kaybolur (Transactional Outbox deseni).
- [ ] Veritabanı şeması `ddl-auto: update` ile yönetiliyor; Flyway/Liquibase migration'larına geçilmeli.

## Öncelik 3: Altyapı ve Docker

- [ ] Docker'daki MongoDB'ye gerçek kullanıcı verisini kopyala (`mongodump` Windows'taki MongoDB'den → `mongorestore` konteynere).
- [ ] İmajları küçült (630–860 MB): daha küçük JRE tabanı ya da `jlink` ile özel JRE.
- [ ] Kafka'yı Zookeeper'sız KRaft moduna geçir (`NodeExists` hatası tamamen ortadan kalkar).
- [ ] GitHub Actions: her PR'da build + test + Docker imajı.
- [ ] Gateway'in `/actuator/health` ucu token istiyor; Docker sağlık kontrolü için `permitAll` yapılmalı (detaylar gizli kalacak şekilde).

## Öncelik 4: Dokümantasyon

- [ ] README güncel değil (eski `configserver/configserver` yolları, "rotalar kapalı" notu). Mimari diyagramı, `docker compose` ile çalıştırma, Postman/Keycloak token alma adımları eklenmeli.
- [ ] OpenAPI/Swagger (springdoc) ile API dokümantasyonu.
