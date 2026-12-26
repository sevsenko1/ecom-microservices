# E-Commerce Microservices

[![CI](https://github.com/sevsenko1/ecom-microservices/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/sevsenko1/ecom-microservices/actions/workflows/ci.yml)

Spring Boot ve Spring Cloud ile yazılmış bir e-ticaret backend'i. Müşteri kayıt olur, ürünleri gezer, sepetine ekler ve
sipariş verir. Sipariş sırasında stok ayrılır ve bildirim servisine Kafka üzerinden haber gider.

Proje bir Spring Boot mikroservis kursunu takip ederek başladı. Ardından baştan incelendi: güvenlik ve veri tutarlılığı
hataları düzeltildi, testler, Docker kurulumu ve CI eklendi. Bulunan her sorun, etkisi ve çözümü
[inceleme kaydında](docs/inceleme-kaydi.md) anlatılıyor.

**Projeyi baştan sona okumak için:** [proje dosyası](docs/proje-dosyasi.md) ([PDF](docs/proje-dosyasi.pdf)). Akışlar diyagramlarla, kararlar nedenleriyle anlatılıyor.

## Mimari

```mermaid
flowchart LR
    client([İstemci]) -->|JWT| gateway[Gateway :8080]
    client -.->|giriş| keycloak[(Keycloak)]
    assistant([AI asistanı]) -->|MCP + JWT| mcp[MCP server :8085]
    mcp --> gateway

    gateway --> user[User :8082]
    gateway --> product[Product :8081]
    gateway --> order[Order :8083]
    gateway -->|rate limit| redis[(Redis)]

    order -->|stok ayır| product
    order --> user
    order -->|OrderCreatedEvent| kafka{{Kafka}}
    kafka --> notification[Notification]

    user --> mongo[(MongoDB)]
    user --> keycloak
    product --> pgproduct[(PostgreSQL: product)]
    order --> pgorder[(PostgreSQL: order)]
```

Order servisi, sepete ekleme sırasında kullanıcıyı user servisinden doğrular, user servisi de kayıt sırasında Keycloak hesabını açar.

Diyagramda olmayan iki servis daha var: **Config Server** (8888) ayarları tek yerden dağıtır, **Eureka** (8761)
servislerin birbirini adıyla bulmasını sağlar. İstekler servisler arasında **Zipkin** ile izlenir.

| Servis | Görevi | Verisi |
|---|---|---|
| `gateway` | Tek giriş kapısı: JWT doğrulama, rol kuralları, rate limit, circuit breaker | Redis |
| `user` | Kullanıcı kaydı ve profil; Keycloak hesabını da açar | MongoDB |
| `product` | Ürünler, arama, stok ayırma ve iade | PostgreSQL |
| `order` | Sepet ve sipariş | PostgreSQL |
| `notification` | Sipariş olaylarını dinler | – |
| `mcp-server` | Claude gibi asistanların ürünlere bakmasını sağlar ([nasıl çalışıyor?](docs/mcp-server.md)) | – |
| `configserver` | Merkezi ayarlar | – |
| `eureka` | Servis kaydı | – |

**Teknolojiler:** Java 21, Spring Boot 4.2, Spring Cloud 2026.0, Spring Security (OAuth2 / JWT), Keycloak, Kafka
(Spring Cloud Stream), PostgreSQL, MongoDB, Redis, Resilience4j, Zipkin, Docker Compose, JUnit 5, Mockito, Testcontainers,
Swagger UI, Spring AI (MCP server), GitHub Actions.

## Öne çıkan kararlar

- **Stoktan fazla satış yapılamaz.** Kontrol ve düşürme tek bir SQL cümlesinde (`UPDATE ... WHERE stock >= :quantity`).
  Son ürüne aynı anda 10 istek gönderen bir test, sadece birinin başarılı olduğunu kanıtlıyor. Kontrol Java'da "önce oku,
  sonra yaz" diye yapıldığında 10 istek de başarılı oluyordu.
- **Kullanıcı kimliği istemciden alınmaz.** Gateway, gelen `X-User-ID` başlığını siler ve yerine token'daki kimliği koyar.
  Böylece gateway üzerinden başkası adına sipariş verilemez.
- **Sipariş kaydedilemezse stok geri verilir.** Stok yetmezse hiçbir ürün ayrılmaz ve 409 döner.
- **Deadlock'a karşı sabit kilit sırası.** Siparişteki ürünler her zaman id sırasıyla kilitlenir.

## Mesajlaşma nasıl değişti?

Sipariş olayları bugün Kafka'dan gidiyor, ama proje RabbitMQ ile başladı. Eski kod git geçmişinde duruyor:

1. **RabbitMQ** ([`fd62064`](https://github.com/sevsenko1/ecom-microservices/commit/fd62064), [`e85ad6c`](https://github.com/sevsenko1/ecom-microservices/commit/e85ad6c)): `order` olayları `RabbitTemplate` ile gönderiyor,
   `notification` `@RabbitListener` ile dinliyordu. Kod doğrudan RabbitMQ'ya bağlıydı.
2. **Spring Cloud Stream** ([`529ee34`](https://github.com/sevsenko1/ecom-microservices/commit/529ee34)): `order`, altta hâlâ RabbitMQ varken `StreamBridge`'e geçti.
3. **Kafka** ([`e8df3d2`](https://github.com/sevsenko1/ecom-microservices/commit/e8df3d2)): Mesaj sistemi değişti. `order` tarafında bağımlılığı ve ayarları değiştirmek yetti,
   mesaj gönderen kod aynı kaldı. `notification` da `@RabbitListener` yerine bir `Consumer` fonksiyonuna geçti.

RabbitMQ bir süre sadece Spring Cloud Bus için kaldı. Bus hiçbir ayarı yenilemediği için ikisi de projeden çıkarıldı.

## Çalıştırma

Gereken tek şey **Docker**. Servisler Docker içinde derlenir; IDE'den çalıştırmak ya da test etmek için JDK 21 de gerekir.
Komutlar reponun kök dizininden çalıştırılır.

### İlk kurulum (bir kez)

**1. Ayar dosyaları.** `.env` dosyaları repoda yok, şu üçünü oluştur:

`product/.env` ve `order/.env` (değerler `docker-compose.yml` içindeki PostgreSQL kullanıcısıyla aynı olmalı):

```env
DB_USER=
DB_PASSWORD=
```

`user/.env` (aşağıda 3. adımda açacağın Keycloak kullanıcısı; `MONGO_URI` sadece IDE'den çalıştırırken kullanılır):

```env
KEYCLOAK_ADMIN_USERNAME=ecom-admin
KEYCLOAK_ADMIN_PASSWORD=
MONGO_URI=mongodb://localhost:27018/userdb
```

**2. Altyapı ve veritabanları** (ilk komuttan sonra PostgreSQL'in açılması için birkaç saniye bekle):

```bash
docker compose up -d
docker exec postgres_container createdb -U sevko123 product
docker exec postgres_container createdb -U sevko123 order
```

**3. Keycloak** (açılması bir dakikayı bulabilir). Realm'i içe aktar ve `user` servisinin hesap açarken kullanacağı yöneticiyi oluştur. Komutlar şifreleri
sorar: ilki `docker-compose.yml` içindeki Keycloak `admin` şifresi, ikincisi `user/.env` dosyasına yazdığın şifre.

```bash
docker cp additionals/keycloak/keycloak-backup/realm-export-ecom-app.json keycloak:/tmp/realm.json
docker exec -it keycloak bash
```

Açılan kabukta:

```bash
cd /opt/keycloak/bin
./kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin
./kcadm.sh create realms -f /tmp/realm.json
./kcadm.sh create users -r ecom-app -s username=ecom-admin -s enabled=true -s email=ecom-admin@example.com -s firstName=Ecom -s lastName=Admin
./kcadm.sh set-password -r ecom-app --username ecom-admin
./kcadm.sh add-roles -r ecom-app --uusername ecom-admin --cclientid realm-management --rolename manage-users --rolename view-clients
exit
```

### Her zaman

```bash
docker compose --profile app up -d --build    # her şeyi başlat
docker compose --profile app stop             # durdur, veriler kalır
```

Servisler config server ve Eureka hazır olana kadar bekler; ilk açılış birkaç dakika sürebilir.

| Adres | Ne |
|---|---|
| http://localhost:8080 | API (gateway) |
| http://localhost:8080/swagger-ui.html | Swagger UI: bütün API, tarayıcıdan denenebilir |
| http://localhost:8085/mcp | MCP server (token ister) |
| http://localhost:8443 | Keycloak |
| http://localhost:8761 | Eureka |
| http://localhost:9411 | Zipkin |
| http://localhost:5050 | pgAdmin |

Bütün portlar `127.0.0.1`'e bağlı, ağdaki başka cihazlar ulaşamaz. IDE'den çalıştırma ve bütün ortam değişkenleri
[CLAUDE.md](CLAUDE.md) dosyasında.

## Deneme

[Postman koleksiyonu](postman/ecom-microservices.postman_collection.json) bütün akışı içerir:

1. Koleksiyonu Postman'e yükle, **Variables** sekmesinde `username`, `email` ve `password` alanlarını doldurup kaydet.
2. **1. klasör:** bir müşteri ve örnek ürünler oluşturur. Bir kez çalıştırmak yeterli.
3. **Authorization → Get New Access Token** ile o müşteri olarak giriş yap.
4. **2. klasör:** ürün listeleme, arama, sepet ve sipariş.
5. **3. klasör:** reddedilmesi gereken istekler (401, 403, 409).

### API

En kolay yol [Swagger UI](http://localhost:8080/swagger-ui.html): sağ üstten API'yi seç (**Users**, **Products**, **Cart and orders**),
**Users → POST /api/users** ile kayıt ol, sonra **Authorize** ile Keycloak'a giriş yap (`client_secret` boş kalır).

Bütün istekler gateway üzerinden (`http://localhost:8080`) ve `Authorization: Bearer <token>` ile gider; sadece kayıt olmak token istemez.

| Metot | Adres | Rol | Açıklama |
|---|---|---|---|
| `GET` | `/api/products` | `USER`, `PRODUCT` | Ürünleri listeler |
| `GET` | `/api/products/{id}` | `USER`, `PRODUCT` | Tek ürün |
| `GET` | `/api/products/search?keyword=` | `USER`, `PRODUCT` | Arama |
| `POST` | `/api/products` | `PRODUCT` | Ürün ekler |
| `PUT` / `DELETE` | `/api/products/{id}` | `PRODUCT` | Günceller (stok hariç) / satıştan kaldırır |
| `PATCH` | `/api/products/{id}/stock` | `PRODUCT` | Stoğu artırır ya da azaltır: `{"change": 5}` |
| `GET` / `POST` | `/api/cart` | `USER`, `ORDER` | Sepeti gösterir / ürün ekler |
| `DELETE` | `/api/cart/items/{productId}` | `USER`, `ORDER` | Sepetten çıkarır |
| `GET` | `/api/orders` | `USER`, `ORDER` | Kendi siparişlerini listeler, en yenisi üstte |
| `POST` | `/api/orders` | `USER`, `ORDER` | Sepeti siparişe çevirir |
| `POST` | `/api/users` | Herkes | Kaydeder |
| `GET` / `PUT` | `/api/users/me` | `USER` | Kendi profilini getirir / günceller |

### Yapay zekâ asistanıyla

Claude Code'a mağazayı tanıtıp "iphone var mı, en ucuzu hangisi?" diye sorabilirsin. Asistan senin token'ınla, sadece okuyarak arar.
Adımlar, akış diyagramı ve kararların nedeni: [docs/mcp-server.md](docs/mcp-server.md).

## Testler

8 serviste toplam 111 test var ve her pull request'te GitHub Actions üzerinde çalışır.

| Tür | Araç | Örnek |
|---|---|---|
| Unit | JUnit 5, Mockito | Toplam tutar, stok iadesi, sepet kuralları |
| Web katmanı | MockMvc, WebTestClient | HTTP kodları, gateway rol kuralları |
| Entegrasyon | Testcontainers | Gerçek PostgreSQL'de eşzamanlı stok ayırma, MongoDB sorguları |
| Açılış | `@SpringBootTest` | Her servis kendi ayarlarıyla ayağa kalkıyor mu? |

```bash
cd product
./mvnw verify        # Windows: .\mvnw.cmd verify
```

Docker açık olmalı (Testcontainers için), ama compose stack'i gerekmez. Testlerin planı ve kaydı
[docs/test-plani.md](docs/test-plani.md) dosyasında.

Çalışan sistemin tamamını denemek için (Windows PowerShell; en az bir kayıtlı kullanıcı gerekir):

```powershell
./scripts/smoke-test.ps1 -NoStart
```

## Bilinen eksikler

- Kayıt ucunda istek sınırı ve e-posta doğrulaması yok.
- Yönetici rolü yok; kullanıcıları listelemek gateway üzerinden kimseye açık değil.
- Servisler gateway'e güveniyor, token'ı kendileri doğrulamıyor.

Tam liste: [TODO.md](TODO.md)
