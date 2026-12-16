# İnceleme ve düzeltme kaydı

Bu dosya, kurs sırasında yazılan projenin baştan incelenmesinde bulunan sorunları ve nasıl
düzeltildiklerini kayıt altında tutar. Her madde şu sırayla yazılır: **sorun**, **etkisi**,
**çözüm** ve **nasıl doğrulandı**. Henüz yapılmayan işler [TODO.md](../TODO.md) dosyasında.

## Başlangıç durumu (13 Aralık 2026)

- 7 servis: configserver, eureka, gateway, product, user, order, notification. Spring Boot 3.4.4,
  Java 21, Spring Cloud 2024.0.x. Her servis kendi `mvnw`'si olan ayrı bir Maven projesi.
- Altyapı (PostgreSQL, MongoDB, Keycloak, Kafka, RabbitMQ, Redis, Zipkin) kısmen
  `docker-compose.yml`'de, kısmen elle başlatılıyordu. Servisler IntelliJ'den çalıştırılıyordu.
- Hiç Dockerfile, hiç gerçek test yoktu (sadece altyapı ister `contextLoads` testleri).
- Sistemin son çalıştırılmasından bu yana iki ay geçmişti; uçtan uca çalışıp çalışmadığı bilinmiyordu.

## 1. Aşama: Çalıştırılabilirlik ve Docker (PR #16)

### Klasör yapısı ve repodaki gereksiz dosyalar
- **Sorun:** Her servis `<servis>/<servis>/` şeklinde iç içe klasördeydi; `logs/` ve Loki/Prometheus
  `.data` klasörleri git'e eklenmişti.
- **Çözüm:** Servisler tek seviyeye taşındı, loglar ve yerel veri `.gitignore`'a eklendi. (`fa695a7`)

### Sabit `localhost` adresleri
- **Sorun:** Config server, Eureka, veritabanı, Kafka, Keycloak, Zipkin adresleri koda ve YAML'a
  `localhost` olarak gömülüydü. Config server, config dosyalarını Windows'taki tam bir klasör
  yolundan okuyordu.
- **Etkisi:** Servisler başka bir makinede ya da konteynerde çalışamazdı.
- **Çözüm:** Her adres varsayılanı `localhost` olan bir ortam değişkenine bağlandı
  (`CONFIG_SERVER_URL`, `EUREKA_URL`, `DB_HOST`, `KAFKA_BROKERS`, …). Config server artık
  `classpath:/config/`'dan okuyor. Değişken listesi `CLAUDE.md`'de. (`e42f407`)

### Kafka ayarındaki yazım hatası
- **Sorun:** order ve notification'da `spring.cloud.stream.kafka.binders.brokers` yazıyordu;
  doğrusu `binder` (tekil).
- **Etkisi:** Ayar sessizce yok sayılıyordu. Servisler sadece varsayılan `localhost:9092`'ye
  denk geldiği için çalışıyordu; başka bir adres verilemezdi.
- **Çözüm:** `binder` olarak düzeltildi. (`e42f407`)

### Gateway testleri derlenmiyordu
- **Sorun:** gateway'in `pom.xml`'inde `spring-boot-starter-test` yoktu.
- **Etkisi:** `mvnw package` test derleme aşamasında hata veriyordu.
- **Çözüm:** Bağımlılık eklendi. (`e42f407`)

### Eksik altyapı ve yanlış RabbitMQ sanal sunucusu
- **Sorun:** RabbitMQ, Redis ve Zipkin compose dosyasında değildi, elle başlatılıyordu.
  RabbitMQ sanal sunucusu varsayılan olarak `guest` ayarlıydı ama böyle bir vhost yoktu.
- **Çözüm:** Üçü de compose'a eklendi; vhost varsayılanı `/` yapıldı. Zipkin, `additionals`
  altındaki ikinci bir compose'da da tanımlıydı ve konteyner adı çakışıyordu; oradan çıkarıldı.
  (`703f8b6`, `9d003b5`)

### Sipariş oluşturma boş cevap dönüyordu
- **Sorun:** `POST /api/orders` 201 dönüyor ama gövdesi boş geliyordu (`OrderController`
  cevabı `ResponseEntity`'ye koymuyordu).
- **Etkisi:** İstemci oluşan siparişin numarasını göremiyordu.
- **Çözüm:** Sipariş cevabı gövdeye eklendi. (`703f8b6`)

### Smoke test
- **Eksik:** Sistemin bir bütün olarak çalıştığını gösteren hiçbir test yoktu.
- **Çözüm:** `scripts/smoke-test.ps1`: altyapı portları, servis sağlığı, config server, Eureka
  kayıtları, gateway'in token'sız isteği reddetmesi ve ürün → sepet → sipariş → Kafka →
  notification akışı. (`703f8b6`)

### Dockerfile'lar ve tüm sistemin Docker'da çalışması
- **Çözüm:** Her servise çok aşamalı Dockerfile (JDK ile derleme, JRE ile çalıştırma, katmanlı
  jar, root olmayan kullanıcı). Uygulama servisleri compose'da `app` profilinde. (`32c110b`)
- Bu sırada çıkan ve düzeltilen sorunlar:
  - **RabbitMQ `ACCESS_REFUSED`:** `guest` kullanıcısı varsayılan olarak sadece aynı makineden
    bağlanabiliyor. Ayrıca servislerin `.env` dosyalarındaki bulut RabbitMQ bilgileri konteynere
    sızıyordu. RabbitMQ'ya `loopback_users []` verildi; compose'daki ortam değişkenleri `.env`'yi
    eziyor.
  - **Başlama sırası:** Servisler config server hazır olmadan başlayıp kapanıyordu (config
    importu `optional:`). Config server ve Eureka'ya sağlık kontrolü, servislere
    `restart: on-failure` eklendi.
  - **Kafka adresi:** Konteynerler ve bilgisayar Kafka'ya farklı adreslerden ulaşmalı. İki
    listener tanımlandı: `kafka:29092` (konteynerler) ve `localhost:9092` (bilgisayar).
  - **Keycloak token doğrulama:** Token'daki issuer `localhost:8443` (tarayıcının gördüğü
    adres), ama gateway konteyneri Keycloak'a `keycloak:8080`'den ulaşıyor. Issuer aynı
    bırakıldı, imza anahtarları `KEYCLOAK_JWK_SET_URI` ile `keycloak:8080`'den alınıyor.
- **Doğrulama:** Smoke test hem IntelliJ modunda hem tam Docker'da geçti; gateway, Postman'den
  gerçek bir Keycloak token'ı ile denendi.

## 2. Aşama: Kimlik ve fiyat hataları (PR #17)

### Herkes başkasının adına sipariş verebiliyordu
- **Sorun:** Sepet ve sipariş uçları kullanıcıyı istemcinin gönderdiği `X-User-ID` başlığından
  alıyordu. Gateway token'ı doğruluyor ama bu başlığa dokunmuyordu.
- **Etkisi:** Geçerli bir token'ı olan herkes, başlığa başka birinin id'sini yazarak onun
  sepetini değiştirebilir ve onun adına sipariş verebilirdi.
- **Çözüm:** Gateway'e `UserIdHeaderFilter` eklendi: istemcinin gönderdiği `X-User-ID`'yi siliyor,
  yerine token'daki `sub` değerini (Keycloak kullanıcı id'si) koyuyor. Order servisi kullanıcıyı
  artık yeni `GET /api/users/keycloak/{keycloakId}` ucundan arıyor. `/api/cart/**` hiçbir rol
  kuralına bağlı değildi; artık `ORDER` ya da `USER` rolü istiyor.
- **Doğrulama:** Postman'den `X-User-ID` göndermeden istek atıldı; order servisine gelen kimliğin
  token'daki `sub` olduğu loglardan görüldü. Sepet kaydı bu kimlikle oluştu.

### Sepette sabit fiyat, toplamda adet yok
- **Sorun:** `CartService` her ürünün fiyatını `1000.00` olarak yazıyordu. `OrderService` sipariş
  toplamını birim fiyatların toplamı olarak hesaplıyor, adedi hesaba katmıyordu.
- **Etkisi:** Her sipariş tutarı yanlıştı.
- **Çözüm:** Sepete ürünün product servisindeki gerçek birim fiyatı yazılıyor; toplam
  `fiyat × adet` toplamı.
- **Doğrulama:** Smoke test 10,50'lik üründen 2 adet sipariş verip toplamın 21,00 olduğunu
  kontrol ediyor.

### Sepete eklemenin neden başarısız olduğu görünmüyordu
- **Sorun:** Order servisi, user servisinden 404 aldığında hata fırlatmıyor, sessizce 400
  dönüyordu; logda iz yoktu.
- **Çözüm:** Ürün bulunamadığında, stok yetmediğinde ve kullanıcı bulunamadığında uyarı logu.
  (`421bce8`)

## 3. Aşama: Yetki, actuator ve portlar (PR #18)

### Her kullanıcı ürün ekleyip silebiliyordu
- **Sorun:** Gateway'de `/api/products/**` için tek kural vardı: `PRODUCT` ya da `USER` rolü.
- **Etkisi:** Sıradan bir müşteri ürün ekleyebilir, fiyat değiştirebilir, ürün silebilirdi.
- **Çözüm:** Okuma `USER` ve `PRODUCT` rolüne, ekleme/güncelleme/silme sadece `PRODUCT` rolüne
  açık.
- **Doğrulama:** Postman'de `USER` token'ı ile `GET /api/products` 200, `POST /api/products` 403.

### Actuator her şeyi dışarı açıyordu
- **Sorun:** Bütün servislerde `management.endpoints.web.exposure.include: "*"`.
- **Etkisi:** `/actuator/env` ortam değişkenlerini (şifreler dahil), `/actuator/heapdump` bellekteki
  her şeyi indirmeye izin veriyordu.
- **Çözüm:** Servisler `health,info,prometheus`, gateway `health,info`, config server
  `health,info,busrefresh` açıyor. Gateway'in `/actuator/health` ucu token istemiyor ama
  ayrıntıları sadece token ile gösteriyor.
- **Doğrulama:** product servisinde `/actuator/env` ve `/actuator/heapdump` 404,
  `/actuator/prometheus` 200.

### Keycloak admin şifresi YAML'daydı
- **Sorun:** `user-service.yml` içinde Keycloak admin kullanıcı adı ve şifresi açık yazılıydı.
- **Çözüm:** `KEYCLOAK_ADMIN_USERNAME` ve `KEYCLOAK_ADMIN_PASSWORD` ortam değişkenleri
  (`user/.env`). Gerekli değişkenler `user/.env.example`'da. Eski şifre git geçmişinde kaldığı için
  gerçek bir ortamda değiştirilmeli.

### Bütün portlar ağa açıktı
- **Sorun:** Compose bütün portları `0.0.0.0`'a yayımlıyordu.
- **Etkisi:** Aynı ağdaki başka bir cihaz servislere doğrudan (gateway'i atlayarak) ve şifresiz
  MongoDB'ye ulaşabilirdi.
- **Çözüm:** Bütün portlar `127.0.0.1`'e bağlandı. Windows'a kurulu MongoDB `127.0.0.1:27017`'yi
  tuttuğu için Docker MongoDB bilgisayar tarafında `27018`'e alındı. (`f70a87a`)

## 4. Aşama: Stok (PR: feature/stock-reservation)

### Sipariş verildiğinde stok düşmüyordu
- **Sorun:** Sepete eklerken stok sadece kontrol ediliyordu; sipariş verildiğinde hiçbir şey
  düşülmüyordu. Sipariş anında da stok yeniden kontrol edilmiyordu.
- **Etkisi:** Aynı ürün stoktan fazla satılabilirdi. Sepete eklendikten sonra tükenen bir ürün de
  sipariş edilebiliyordu.
- **Çözüm:**
  - product servisinde iki yeni uç: `POST /api/products/stock/reserve` ve
    `POST /api/products/stock/release`. Gövde `[{"productId": 1, "quantity": 2}]` biçiminde bir
    liste. Bu uçlar gateway üzerinden sadece `PRODUCT` rolüne açık; order servisi onları Eureka
    üzerinden doğrudan çağırıyor.
  - Stok tek bir SQL cümlesiyle düşülüyor:
    `UPDATE … SET stock = stock - adet WHERE id = … AND active AND stock >= adet`. Kontrol ve
    güncelleme veritabanında aynı anda yapıldığı için aynı anda gelen iki sipariş son ürünü
    birlikte alamaz; stok eksiye düşmez.
  - Bir siparişteki bütün ürünler tek bir işlemde (transaction) düşülüyor: biri yetmezse hepsi
    geri alınıyor ve 409 dönüyor. Ürünler her istekte id sırasıyla işleniyor; böylece aynı ürünleri
    içeren iki sipariş birbirini kilitlemiyor (deadlock).
  - Sıfır ya da negatif adet 400 ile reddediliyor. Aksi halde "düşür" isteği stoğu artırırdı.
  - order servisi siparişi kaydetmeden önce stoğu ayırtıyor. Stok yetmezse sipariş 409 ile
    reddediliyor ve sepet olduğu gibi kalıyor. Sipariş kaydı başarısız olursa ayrılan stok geri
    veriliyor (telafi işlemi). Sipariş kaydedildikten sonraki hatalar stoğu geri vermiyor, çünkü
    sipariş artık var.
- **Doğrulama:**
  - Smoke test: stoğu 5 olan üründen 2 adet sipariş sonrası stok 3. 999 adet ayırtma 409 dönüyor
    ve stoğu değiştirmiyor. Negatif adet 400.
  - Elle: sepete 2 adet eklendi, ardından stoktan 1 adet başka biri tarafından alındı. Sipariş
    409 döndü, stok 1'de kaldı, sepet korundu.
- **Bilinen sınırlar** (TODO.md'de):
  - Stok iadesi de başarısız olursa sadece hata logu yazılıyor; stok elle düzeltilmeli.
  - Ayırtma isteği zaman aşımına uğrarsa order servisi stoğun düşülüp düşülmediğini bilemiyor.
  - Sipariş kaydedilip Kafka olayı gönderilemezse olay kayboluyor (Transactional Outbox).
  - Sipariş iptali diye bir akış yok; olsaydı stoğu geri vermesi gerekirdi.
  - Daha olgun bir çözüm, olay tabanlı bir saga: order "sipariş oluşturuldu" olayı yayınlar,
    product stoğu ayırıp "stok ayrıldı" ya da "stok yetersiz" olayı döner.

## Hâlâ açık olanlar

Öncelik sırasıyla [TODO.md](../TODO.md) dosyasında.