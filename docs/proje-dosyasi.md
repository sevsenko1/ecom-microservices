# E-Commerce Microservices: Proje Dosyası

Spring Boot ve Spring Cloud ile yazılmış, sekiz servisten oluşan bir e-ticaret backend'i.

Kaynak kod: [github.com/sevsenko1/ecom-microservices](https://github.com/sevsenko1/ecom-microservices) · Aralık 2026

## 1. Proje nedir?

Müşteri kayıt olur, giriş yapar, ürünleri gezer, sepetine ekler ve sipariş verir. Sipariş verildiği anda stok ayrılır, sipariş kaydedilir
ve bildirim servisi olaydan haberdar olur. Claude gibi bir yapay zekâ asistanı da müşterinin kendi yetkisiyle mağazada ürün arayabilir.

Proje, tek parça bir uygulamayı mikroservislere bölmeyi öğreten bir Spring Boot kursuyla başladı. Kurs bittikten sonra baştan incelendi ve
gerçek bir sistemde sorun çıkaracak noktalar düzeltildi. Sonradan eklenenler:

- Aynı ürünün stoktan fazla satılmasını ve başkası adına sipariş verilmesini önleyen düzeltmeler
- Testler ve her değişiklikte çalışan CI
- Bütün sistemin Docker ile ayağa kalkması
- Spring Boot 3.4'ten 4.2'ye geçiş
- Tarayıcıdan denenebilen API dokümantasyonu (Swagger UI) ve yapay zekâ asistanları için MCP server

| Konu | Kullanılan |
|---|---|
| Dil ve çatı | Java 21, Spring Boot 4.2, Spring Cloud 2026.0 |
| Güvenlik | Keycloak, OAuth2 / JWT, Spring Security |
| Veri | PostgreSQL, MongoDB, Redis |
| Mesajlaşma | Kafka (Spring Cloud Stream) |
| Dayanıklılık ve izleme | Resilience4j, Zipkin |
| Yapay zekâ | Spring AI ile MCP server |
| Test ve teslim | JUnit 5, Mockito, Testcontainers, GitHub Actions, Docker Compose |

## 2. Mimari

Dışarıdan gelen her istek **gateway**'den geçer. Servisler kendi verisine sahiptir ve birbirinin veritabanına dokunmaz.

```mermaid
flowchart LR
    client([Müşteri]) -->|JWT| gateway[Gateway :8080]
    assistant([AI asistanı]) -->|MCP + JWT| mcp[MCP server :8085]
    mcp --> gateway
    client -.->|giriş| keycloak[(Keycloak)]
    gateway --> user[User :8082]
    gateway --> product[Product :8081]
    gateway --> order[Order :8083]
    order -->|stok| product
    order --> user
    order -->|olay| kafka{{Kafka}}
    kafka --> notification[Notification]
    user --> mongo[(MongoDB)]
    user --> keycloak
    product --> pgp[(PostgreSQL)]
    order --> pgo[(PostgreSQL)]
```

| Servis | Görevi | Verisi |
|---|---|---|
| `gateway` | Tek giriş kapısı: token ve rol kontrolü, yönlendirme, ürünlerde istek sınırı | Redis |
| `user` | Kayıt ve profil; Keycloak hesabını da açar | MongoDB |
| `product` | Ürünler, arama, stok ayırma ve iade | PostgreSQL |
| `order` | Sepet ve sipariş | PostgreSQL |
| `notification` | Sipariş olaylarını dinler, şimdilik sadece kaydını tutar | – |
| `mcp-server` | Yapay zekâ asistanlarının ürünlere bakmasını sağlar | – |
| `configserver` | Ayarları tek yerden dağıtır | – |
| `eureka` | Servislerin birbirini adıyla bulmasını sağlar | – |

Servisler iki şekilde konuşur. Cevap hemen gerekiyorsa **HTTP** kullanılır: sipariş, stok ayrılmadan tamamlanamaz. Cevap beklenmiyorsa **Kafka**
kullanılır: bildirim servisi kapalı olsa bile sipariş verilebilir, olay Kafka'da bekler.

## 3. Kayıt ve giriş

Şifreler projede hiç saklanmaz, bu iş Keycloak'ındır. MongoDB'de sadece profil bilgisi ve Keycloak kimliği durur.

```mermaid
sequenceDiagram
    actor M as Müşteri
    participant G as Gateway
    participant U as User
    participant K as Keycloak
    participant D as MongoDB
    M->>G: POST /api/users (token gerekmez)
    G->>U: isteği iletir
    U->>D: E-posta kayıtlı mı?
    U->>K: Hesap aç, USER rolü ver
    K-->>U: Keycloak kimliği
    U->>D: Profili kaydet
    U-->>M: 200
    Note over U,D: Hesap açıldıktan sonra bir adım başarısız olursa Keycloak hesabı geri silinir
    M->>K: Giriş yap (OAuth2 + PKCE)
    K-->>M: Token (5 dakika geçerli)
    M->>G: GET /api/products + token
    Note over G: İmzayı, süreyi ve rolü kontrol eder
    G-->>M: 200
```

Gateway her istekte Keycloak'a sormaz. Keycloak'ın açık anahtarlarını bir kez alır ve token'ın imzasını kendisi doğrular.

## 4. Sipariş

```mermaid
sequenceDiagram
    actor M as Müşteri
    participant G as Gateway
    participant O as Order
    participant P as Product
    participant K as Kafka
    participant N as Notification
    M->>G: POST /api/orders + token
    Note over G: X-User-ID başlığını token'daki kimlikle değiştirir
    G->>O: isteği iletir
    Note over O: Sepeti kilitler
    O->>P: Stok ayır (hepsi ya da hiçbiri)
    alt Stok yetmiyor
        P-->>O: 409
        O-->>M: 409, sepet olduğu gibi kalır
    else Stok ayrıldı
        P-->>O: 200
        Note over O: Siparişi kaydeder, sepeti boşaltır
        O->>K: OrderCreatedEvent
        O-->>M: 201, sipariş onaylandı
        K->>N: Olayı iletir
    end
```

Üç ayrıntı önemli:

- **Stok tek bir SQL cümlesiyle düşer:** `UPDATE ... SET stock = stock - :adet WHERE stock >= :adet`. Kontrol ve düşürme aynı anda yapıldığı için iki kişi son
  ürünü birlikte alamaz.
- **Sepet kilitlenir.** Müşteri düğmeye iki kez basarsa ikinci istek bekler, sonra sepeti boş bulur. Tek sipariş oluşur.
- **Olay, sipariş kaydedildikten sonra gönderilir.** Böylece kaydedilmemiş bir sipariş için bildirim gitmez.

## 5. Bir şey ters giderse?

| Durum | Sistem ne yapar? |
|---|---|
| Sepetteki bir ürünün stoğu yetmiyor | Hiçbir ürünün stoğu düşmez, sipariş 409 ile reddedilir |
| Stok ayrıldı ama sipariş kaydedilemedi | Ayrılan stok geri verilir |
| Müşteri sipariş düğmesine iki kez bastı | Tek sipariş oluşur, ikinci istek 400 alır |
| Sepete eklerken product ya da user cevap vermiyor | Yarım saniye arayla toplam üç kez denenir, olmazsa 503 döner |
| Bir servis bağlantıyı kabul edip cevap vermiyor | Order ve user 5 saniye sonra beklemeyi bırakır |
| Ürün listesi alınamıyor | Gateway tekrar dener, sorun sürerse circuit breaker devreye girer ve 503 ile açık bir mesaj döner |
| Kayıt sırasında MongoDB kapalı | Açılan Keycloak hesabı silinir, müşteri sonra yeniden kayıt olabilir |
| Bildirim servisi kapalı | Sipariş etkilenmez, olay Kafka'da bekler |

## 6. Güvenlik

- **Kimlik istemciden alınmaz.** Gateway, dışarıdan gelen `X-User-ID` başlığını siler ve yerine token'daki kimliği yazar. İlk sürümde bu başlığa
  güveniliyordu, yani giriş yapmış herkes başkası adına sipariş verebilirdi.
- **Kurallar tek yerdedir.** Mağazaya gelen her istek, yapay zekâ asistanından gelenler de, gateway'deki kontrolden geçer. Docker'daki portlara sadece aynı bilgisayardan ulaşılır.
- **Servislerin kodunda şifre yoktur.** Şifreler repoya girmeyen `.env` dosyalarından gelir. `docker-compose.yml` içindekiler sadece yerel geliştirme içindir.

| İşlem | Kim yapabilir? |
|---|---|
| Kayıt olmak | Herkes |
| Ürünlere bakmak | `USER`, `PRODUCT` |
| Ürün eklemek, değiştirmek, silmek | `PRODUCT` |
| Sepet ve sipariş | `USER`, `ORDER` (sadece kendi sepeti ve siparişleri) |
| Profil | `USER` (sadece kendisininki) |
| Bütün kullanıcıları listelemek | Gateway üzerinden kimse |

## 7. Yapay zekâ asistanı (MCP)

MCP (Model Context Protocol), asistanların dış sistemlerdeki araçları bulup kullanması için ortak bir standarttır. `mcp-server` iki araç sunar:
`search_products` ve `get_product`. Projeden bir yapay zekâ modeli çağrılmaz, API anahtarı da gerekmez: asistan projeye bağlanır.

```mermaid
sequenceDiagram
    actor M as Müşteri
    participant A as AI asistanı
    participant S as mcp-server
    participant G as Gateway
    participant P as Product
    M->>A: iphone var mı, en ucuzu hangisi?
    Note over A: Araç açıklamalarını okur, search_products aracını seçer
    A->>S: search_products(iphone) + müşterinin token'ı
    Note over S: Token yoksa ya da geçersizse 401
    S->>G: GET /api/products/search + aynı token
    G->>P: Yetki uygunsa iletir
    P-->>G: Ürünler
    G-->>S: Ürünler
    S-->>A: Ad, fiyat, stok
    A-->>M: Fiyatları karşılaştırıp cevap verir
```

Asistan, müşteri ne görebiliyorsa onu görür. Araçlar sadece okuma yapar: asistan soruyu yanlış anlasa bile sipariş veremez ve bir şey silemez.
Bağlantı Claude Code ile denendi; asistan ürünleri güncel fiyat ve stoklarıyla listeledi.

## 8. Testler ve CI

Sekiz serviste toplam **111 test** var.

| Tür | Neyi kontrol eder? | Araç |
|---|---|---|
| Unit | Toplam tutar, stok iadesi, sepet kuralları | JUnit 5, Mockito |
| Web katmanı | HTTP kodları, hatalı girdi, gateway rol kuralları | MockMvc, WebTestClient |
| Entegrasyon | Gerçek PostgreSQL ve MongoDB üzerinde sorgular ve eşzamanlılık | Testcontainers |
| Smoke | Çalışan sistemin tamamında ürün, sepet, sipariş ve bildirim akışı | PowerShell |

En önemli test, stoğu bir olan ürüne aynı anda 10 istek gönderir ve sadece birinin başarılı olduğunu doğrular.

GitHub Actions, her pull request'te sekiz servisi ayrı ayrı derler ve test eder. Smoke test CI'ın parçası değildir, çalışan sisteme karşı elle başlatılır.

## 9. Kararlar ve nedenleri

| Karar | Neden? | Bedeli |
|---|---|---|
| Her servisin kendi verisi | Bir servis, diğerinin tablolarını bilmeden değişebilir | Servisler arası tek bir transaction yok; geri alma elle yazılır |
| Stok için HTTP | Müşteri sonucu hemen öğrenmeli | Product kapalıysa sipariş verilemez |
| Bildirim için Kafka | Bildirim gecikse de sipariş beklememeli | Çalıştırılacak bir sistem daha |
| Kimlik için Keycloak | Şifre saklamak ve giriş yazmak riskli bir iş | Kurulumu uzun, kayıtta iki sistem uyumlu tutulmalı |
| Token kontrolü gateway'de | Kurallar tek yerde, okuması kolay | Gateway'i atlayan biri kontrole takılmaz |
| Araçlar sadece okur | Asistanın hatası mağazayı bozamaz | Asistanla sipariş verilemez |

**Mesajlaşma üç adımda değişti.** Proje RabbitMQ ile başladı, sonra Spring Cloud Stream'e, en son Kafka'ya geçti. Cloud Stream araya bir katman koyduğu için
Kafka'ya geçerken `order` servisinde mesaj gönderen kod değişmedi; bağımlılık ve ayarlar değişti.

## 10. Bilinen eksikler

Bunlar bilinen ve kayda geçmiş sınırlar:

- **Olay kaybolabilir.** Sipariş kaydedildikten hemen sonra servis çökerse Kafka olayı gönderilemez. Çözümü Transactional Outbox desenidir.
- **Stok iadesi garanti değil.** İade isteği de başarısız olursa sadece kaydı tutulur, stok elle düzeltilir. Çözümü olay tabanlı bir saga'dır.
- **İç servisler token kontrol etmiyor.** Gateway'e güveniyorlar. Gerçek bir ortamda ağdan ayrılmalı ya da token'ı kendileri de doğrulamalılar.
- **Kayıt ucunda istek sınırı ve e-posta doğrulaması yok.**
- **Veritabanı şeması otomatik güncelleniyor.** Gerçek bir ortamda Flyway ya da Liquibase gerekir.
- **MCP server token'ı olduğu gibi iletiyor.** Doğrusu, Keycloak token exchange ile bu iş için ayrı bir token almaktır.
