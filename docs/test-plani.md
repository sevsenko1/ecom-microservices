# Test planı ve kaydı

Bu dosya projenin testlerini planlar ve yazılan her testi kayıt altına alır. Testler birlikte
yazılıyor: her yeni test türünün **ilk örneğini Claude** yazıp açıklıyor, **sonrakileri sen**
yazıyorsun, Claude inceliyor.

- `[x]` yazıldı ve geçiyor, `[ ]` sırada.
- **Kim:** `Claude` (örnek, açıklamalı) ya da `Sen` (alıştırma).
- **Neyi korur:** testin hangi hatanın geri gelmesini engellediği (ayrıntılar
  [inceleme-kaydi.md](inceleme-kaydi.md) dosyasında).

## Nasıl test yazıyoruz (kurallar)

1. **İsim:** `metot_durum_beklenenSonuç`, örneğin `addToCart_notEnoughStock_returnsFalseAndSavesNothing`.
   Test kırıldığında adından neyin bozulduğu anlaşılmalı.
2. **Yapı:** her test `// Given` (hazırlık), `// When` (eylem), `// Then` (kontrol) bölümlerinden oluşur.
3. **Tek davranış:** bir test tek bir şeyi kontrol eder.
4. **Sadece kontrol ettiğin şey test sonucunu belirlemeli.** Geri kalan her şey "yolunda" olarak
   hazırlanır. (Ders: stok testi, kullanıcı kontrolü yüzünden yanlış sebepten geçiyordu.)
5. **Kırmızıyı gör:** her yeni testten sonra kodu bilerek boz, testin kırıldığını gör, geri al.
6. **Davranışı test et, nasıl yapıldığını değil:** "fiyat doğru mu?" diye sor, "hangi gizli metot
   kaç kere çağrıldı?" diye sorma.

## Kopya kâğıdı

| Ne yapmak istiyorum | Nasıl |
|---|---|
| Sahte nesne (mock) | Alana `@Mock`, test edilen sınıfa `@InjectMocks`, sınıfa `@ExtendWith(MockitoExtension.class)` |
| Sahte nesne şunu döndürsün | `when(mock.metot(arg)).thenReturn(değer);` |
| Sahte nesne hata fırlatsın | `when(mock.metot(arg)).thenThrow(new RuntimeException());` |
| Kullanılmayabilecek bir senaryo | `lenient().when(...)` |
| Metot çağrıldı mı? | `verify(mock).metot(arg);` |
| Metot hiç çağrılmadı mı? | `verify(mock, never()).metot(any());` |
| Metoda ne gönderildi? | `ArgumentCaptor<Tip> c = ArgumentCaptor.forClass(Tip.class); verify(mock).metot(c.capture()); c.getValue()` |
| Değer kontrolü | `assertThat(x).isTrue() / isFalse() / isEqualTo(y) / isNull()` |
| Para (`BigDecimal`) kontrolü | `assertThat(fiyat).isEqualByComparingTo("10.50")`, `isEqualTo` değil |
| Hata fırlatılmalı | `assertThatThrownBy(() -> servis.metot()).isInstanceOf(XException.class);` |

Çalıştırma: IntelliJ'de metodun ya da sınıfın yanındaki yeşil ▶. Komut satırında:
`cd <servis>; .\mvnw.cmd test "-Dtest=SinifAdiTest"`.

## Çalışma sırası (17 Aralık 2026'da kararlaştırıldı)

1. CartService'in son testi (sepetten silme), sonra order servisi kapanır.
2. ProductService. **Mola.**
3. UserService.
4. Gateway `UserIdHeaderFilter`. **Mola.**
5. Web katmanı (`@WebMvcTest`). **Mola.**
6. Entegrasyon testleri (Testcontainers). **Mola.**
7. Mongo'yu toparlamak (TODO.md'deki madde), ardından Postman ile temiz veri ve repoya bir Postman Collection.
8. `contextLoads` testlerini konuşup çözmek, ardından GitHub Actions ile CI.
9. (Öneri) MCP sunucusu: önce sadece ürün okuma. Sonra README ve CV.

## Aşama 1: Unit testler (JUnit 5 + Mockito)

Spring, veritabanı ya da ağ yok. Hızlı ve çok sayıda. Yeni kavramlar: mock, stub, verify, ArgumentCaptor.

### order: `CartService` (`CartServiceTest`)
- [x] Yeni ürün sepete gerçek fiyatla eklenir. **Claude.** Neyi korur: sabit 1000.00 fiyat hatası.
- [x] Sepette olan ürün eklenince adet artar, fiyat güncellenir. **Claude.**
- [x] Stok yetmezse `false` döner, hiçbir şey kaydedilmez. **Sen.**
- [x] Kullanıcı bulunamazsa `false` döner, hiçbir şey kaydedilmez. **Sen.**
- [x] Sepetten ürün silme: ürün sepetteyse silinir ve `true`, değilse `false`. **Sen** (2 test).

### order: `OrderService` (`OrderServiceTest`)
- [x] Sepet boşsa sipariş oluşmaz, stok da istenmez. **Sen.**
- [x] Toplam `fiyat × adet` toplamıdır, sipariş kaydedilir, Kafka olayı gönderilir. **Claude.**
  Neyi korur: toplamda adedin yok sayılması.
- [x] Stok yetmezse 409 fırlatılır, sipariş kaydedilmez, sepet silinmez. **Claude** (yeni kavram:
  `assertThatThrownBy`). Neyi korur: stoktan fazla satış.
- [x] Sipariş kaydı başarısız olursa ayrılan stok iade edilir. **Sen** (yeni kavram: `thenThrow`).
- [x] Sipariş kaydedildikten sonra sepet temizlenir. Ayrı test gerekmedi: ilk test
  (`createOrder_totalIsPriceTimesQuantity_...`) bunu `verify(cartService).clearCart(USER_ID)` ile zaten kontrol ediyor.

### product: `ProductService` (`ProductServiceTest`)
- [x] Boş liste ile stok ayırma 400 verir. **Sen.**
- [x] Sıfır ya da negatif adet 400 verir, repository'ye hiç gidilmez. **Sen.** Neyi korur: "düşür"
  isteğinin stoğu artırması.
- [x] Repository 0 dönerse (stok yetmedi) `InsufficientStockException` fırlatılır. **Claude.**
- [x] Ürünler id sırasıyla işlenir (deadlock'a karşı). **Claude** (yeni kavram: `InOrder`).
- [x] Ürün silme, ürünü veritabanından silmez, `active=false` yapar. **Sen.**
- [x] Olmayan ürün istenince boş sonuç döner. **Sen.**

### user: `UserService` (`UserServiceTest`)
- [x] Keycloak id ile kullanıcı bulunur / bulunamaz. **Sen** (2 test). Neyi korur: kimlik düzeltmesi (PR #17).
- [x] Kayıtta önce Keycloak'ta kullanıcı açılır, Mongo'ya Keycloak id'si ile kaydedilir. **Claude.**
- [x] Olmayan kullanıcı güncellenmek istenince `false` döner. **Sen.**

### gateway: `UserIdHeaderFilter` (`UserIdHeaderFilterTest`)
- [x] İstemcinin gönderdiği `X-User-ID` silinir, yerine token'daki `sub` konur. **Claude**
  (yeni kavram: reaktif kod, `StepVerifier`). Neyi korur: başkası adına sipariş açığı.
- [x] Token yoksa `X-User-ID` hiç gönderilmez. **Sen.**

### notification
Test yazmıyoruz: servis sadece gelen olayı loga yazıyor, test edilecek bir mantık yok.
"Her şeyin testi yazılmaz, mantığı olan yerin testi yazılır." Mülakatta da söylenebilir.

## Aşama 2: Web katmanı testleri (`@WebMvcTest` + `MockMvc`)

Sadece controller katmanı ayağa kalkar: URL, JSON, HTTP durum kodları. Servisler yine mock.

- [x] `ProductController`: ürün oluşturma 201 ve gövdesi, olmayan ürün 404, stok yetmezse 409. **Claude.**
- [x] `ProductController`: negatif adet 400. **Sen.**
- [x] `CartController`: `X-User-ID` başlığı yoksa 400. **Sen.**
- [x] `OrderController`: başarılı sipariş 201 ve gövdede sipariş id'si; boş sepet 400. **Sen.**
  Neyi korur: 201 dönüp gövdenin boş gelmesi.
- [x] Gateway güvenlik kuralları (`WebTestClient` + sahte JWT): token yoksa 401; `USER` ürün okur,
  ürün ekleyemez (403); `/actuator/health` token istemez. **Claude** (4 test), `USER` ürün ekleyemez
  testi **Sen.** Neyi korur: PR #18 rol kuralları.

## Aşama 3: Entegrasyon testleri (Testcontainers)

Test sırasında gerçek PostgreSQL / MongoDB konteyneri açılır. Yavaş ama gerçekçi.

- [x] `ProductRepository.decreaseStock`: stok yeterli, stok yetersiz, ürün pasif. **Claude** (3 test).
- [x] **Aynı anda sipariş:** stoğu 1 olan ürüne aynı anda 10 ayırma isteği → sadece biri başarılı,
  stok 0. **Claude.** Neyi korur: stoktan fazla satış. Projenin en öğretici testi.
- [x] `UserRepository.findByKeycloakId` (MongoDB konteyneri). **Sen** (2 test).
- [ ] (İsteğe bağlı) Sipariş verilince Kafka'ya olay gidiyor mu (Kafka konteyneri).

## Aşama 4: Kurs testlerini düzeltmek

- [x] Her serviste kurstan kalan `contextLoads` testleri var. Bunlar config server, Eureka ve
  veritabanı açık değilse kırılıyor; CI'da kesin kırılırlar. Seçenekler: silmek ya da test
  profilinde config server ve Eureka'yı kapatıp veritabanını Testcontainers ile vermek.
  **Karar (19 Aralık 2026):** düzeltildi, silinmedi.

## Aşama 5: CI ve raporlama

- [x] GitHub Actions: her PR'da her servis için `mvnw verify`. (`.github/workflows/ci.yml`)
- [ ] Mockito'nun Java 21 uyarısını kaldırmak (Surefire `argLine` ayarı).
- [ ] JaCoCo ile test kapsama raporu. Hedef bir yüzde değil, neyin test edilmediğini görmek.
- [x] README'ye CI rozeti. Test sayısı README yenilenirken eklenecek.

## Kayıt

### 16 Aralık 2026
- `order` servisine ilk unit testler eklendi: `CartServiceTest`, 4 test, hepsi geçiyor.
- İlk iki testi Claude yazdı (fiyat ve adet). Stok yetersiz ve kullanıcı bulunamadı testlerini sen yazdın.
- **Öğrenilenler:**
  - Mock (sahte nesne), `when/thenReturn`, `verify`, `never()`, `ArgumentCaptor`, `isEqualByComparingTo`.
  - Bir testin kırmızı olduğunu görmek: sabit 1000 fiyatı geri konunca test "10.50 bekliyordum, 1000.0 geldi" dedi.
  - **Yanlış sebepten geçen test:** stok kontrolü bozulduğunda stok testi yine yeşildi, çünkü
    kullanıcı mock'u `null` dönüyor ve kod başka bir yerden reddediyordu. Çözüm: kullanıcıyı
    "var" olarak hazırlamak (`lenient()`), böylece testi kırabilecek tek şey stok kontrolü oldu.
  - IntelliJ çıktısındaki Mockito/Java uyarıları hata değil; test sonucu yeşil tik ve
    "tests passed" satırından okunur.

### 17 Aralık 2026
- `OrderServiceTest` eklendi, 4 test, hepsi geçiyor. `OrderService` için plan tamamlandı.
- Claude yazdı: toplam `fiyat × adet` (sipariş kaydı ve Kafka olayı dahil) ve stok yetmezse 409.
  Boş sepet ve "kayıt patlarsa stok iade edilir" testlerini sen yazdın.
- **Öğrenilenler:**
  - `thenAnswer`: mock'a sabit bir değer yerine bir davranış öğretmek ("sana gelen siparişe id verip geri ver").
  - `assertThatThrownBy(() -> ...)`: bir satırın hata fırlatması gerektiğini test etmek.
  - `Optional` için `isPresent()` / `isEmpty()`; "herhangi bir liste" için `anyList()`.
  - Kırmızıyı görmek: toplamda adet yok sayılınca test "27.00 bekliyordum, 12.50 geldi" dedi;
    boş sepet kontrolü kaldırılınca boş sepet testi 409 ile düştü; stok iadesi kaldırılınca
    test "Wanted but not invoked" dedi.
  - `thenThrow(new RuntimeException(...))`: mock'a hata fırlatmayı öğretmek (veritabanı çöktü gibi).
  - `verify` satırı metodun çağrılış şekliyle aynı olmalı: metot parametre alıyorsa `verify` içinde de verilir
    (önemsizse `anyList()`, `anyString()`, `any()`).
  - Her metodu değil, içinde karar (`if`) olan kodu test ederiz; sadece repository'ye ileten metotlar test edilmez.
- **Testler sırasında fark edilen:** sepete eklerken stok kontrolü sepette zaten olan adedi saymıyor
  (stok 5, sepette 4, +3 eklenebiliyor). Sipariş anındaki stok ayırma bunu 409 ile yakalıyor.
  Henüz düzeltilmedi.
- Sepetten silme testleri eklendi (sen yazdın): `CartServiceTest` 6 test, order servisi tamamlandı.
- `ProductServiceTest` eklendi, 6 test. Claude: stok yetmezse `InsufficientStockException`, ürünler
  id sırasıyla işlenir. Sen: boş liste 400, negatif adet 400, soft delete, olmayan ürün boş sonuç.
- **Öğrenilenler:**
  - `InOrder`: "çağrıldı mı?" değil, "bu sırayla mı çağrıldı?" Sıralama kaldırılınca test
    "Verification in order failure" dedi.
  - **Deadlock:** iki istek aynı satırları ters sırayla kilitlerse birbirini sonsuza kadar bekler; hep aynı sırayla kilitlemek çözer.
  - 400 ile 409'un farkı: `ResponseStatusException` (400) "istek bozuk", `InsufficientStockException`
    (409) "istek düzgün ama stok yok".
  - `Optional.of(x)` dolu kutu, `Optional.empty()` boş kutu.
  - **Soft delete:** ürün silinmez, `active=false` yapılır; eski siparişler bozulmaz.
- `UserServiceTest` eklendi, 4 test. Claude: kayıtta önce Keycloak hesabı açılır, Mongo'ya Keycloak
  id'si ile kaydedilir (id satırı kaldırılınca "kc-123 bekliyordum, null geldi"). Sen: Keycloak id ile
  bulunur / bulunamaz, olmayan kullanıcı güncellenmez.
- `UserIdHeaderFilterTest` eklendi (gateway), 2 test. Claude: giriş yapmış kullanıcının sahte header'ı
  token'daki id ile değiştirilir (silme kaldırılınca servislere `["someone-else", "kc-123"]` gitti).
  Sen: giriş yoksa header tamamen silinir.
- **Öğrenilenler:**
  - Reaktif kod biri çalıştırana kadar hiçbir şey yapmaz; `StepVerifier.create(...).verifyComplete()`
    çalıştırır ve hatasız bittiğini kontrol eder.
  - Sahte `chain`: filtreden sonraki adımın yerine geçer, kendisine gelen isteği saklar; test o isteğe bakar.
  - `contextWrite(ReactiveSecurityContextHolder.withAuthentication(...))`: testte "bu kişi giriş yaptı" demek.
- **Testler sırasında fark edilen:** `addUser` önce Keycloak'ta hesap açıyor, sonra Mongo'ya kaydediyor.
  Mongo kaydı patlarsa (örneğin aynı e-posta) Keycloak'ta sahipsiz bir hesap kalıyor. Henüz düzeltilmedi.
- **Aşama 2 tamamlandı (web katmanı), 13 test:**
  - `ProductControllerTest` 4: Claude 201 + gövde, 404, 409; sen negatif adet 400.
  - `OrderControllerTest` 2 (sen): başarılı sipariş 201 + id, boş sepet 400.
  - `CartControllerTest` 1 (sen): `X-User-ID` yoksa 400, servis hiç çağrılmaz.
  - `SecurityConfigTest` (gateway) 5: Claude token yoksa 401, health açık, `USER` ürün okur, `PRODUCT` ürün ekler;
    sen `USER` ürün ekleyemez (403). Gateway'e test kapsamında `spring-security-test` eklendi.
  - Kırmızı: 201 yerine 200 dönünce "Status expected 201 but was 200"; health kuralı silinince "200 bekliyordum, 401 geldi".
- **Öğrenilenler:**
  - `@WebMvcTest` / `@WebFluxTest`: Spring'in sadece web kısmı açılır; servisler `@MockitoBean` ile sahte.
  - `MockMvc` (normal servisler) ve `WebTestClient` (reaktif gateway): kod içindeki Postman.
  - `jsonPath("$.id")`: `$` cevabın tamamı, `.id` içindeki alan.
  - `void` metotta hata fırlatmak: `doThrow(...).when(mock).metot(...)`.
  - Katmanlar: servis `Optional<OrderResponse>` döndürür, `ResponseEntity`'yi (HTTP kodu) controller üretir.
  - 401 "kimsin?" (giriş yok), 403 "tanıyorum ama yetkin yok". `mockJwt()` ile rol vererek token taklit edilir.
  - Güvenlik testinde arkaya her şeye 200 dönen bir yedek controller koymak: kod sadece güvenliğin kararını gösterir.

### 19 Aralık 2026
- **Aşama 3 tamamlandı (entegrasyon testleri), 6 test.** `product` ve `user` servislerine Testcontainers eklendi (1.21.4; Spring Boot'un getirdiği
  1.20.6, Docker 29 ile "Could not find a valid Docker environment" veriyor).
- `ProductRepositoryTest` 3 test ve `ProductServiceConcurrencyTest` 1 test (Claude), gerçek PostgreSQL 14 üzerinde.
- Kırmızı: SQL'deki stok koşulu silinince 10 isteğin 10'u da başarılı oldu. Aynı koşul "önce oku, kontrol et,
  sonra kaydet" şeklinde Java'da yazılınca da 10'u başarılı oldu: yani koşulun SQL cümlesinin içinde olması şart.
- **Testler sırasında fark edilen:** `User.email` üzerindeki `@Indexed(unique = true)` etkisiz. Spring Data MongoDB
  index'i kendiliğinden oluşturmuyor; aynı e-posta ile iki kayıt kabul edildi. Henüz düzeltilmedi.
- `UserRepositoryTest` 2 test (sen), gerçek MongoDB üzerinde: iki kullanıcıdan doğru olan gelir; olmayan id boş sonuç verir.
- İsteğe bağlı Kafka testi şimdilik yazılmadı.
- **Öğrenilenler:**
  - Testcontainers: test başlarken Docker'da gerçek veritabanı açılır, bitince silinir. Mock yok, `when(...)` yok.
  - `isPresent()` kutu dolu mu, `isEmpty()` kutu boş mu; içindekine `.get()` ile bakılır. Kutu, içindeki değere eşit değildir.
  - **Test sadece baktığı şeyi yakalar:** Keycloak id'si ile arayıp yine Keycloak id'sini kontrol eden test, e-posta
    yanlışken de yeşil kaldı. Aramada kullanılmayan bir bilgiyi (e-posta) kontrol etmek daha güçlü.
  - Kırmızıyı görmek: beklenen e-posta değiştirilince "ayse@example.com bekliyordum, fakeayse@email.com geldi".
- **Mongo toparlandı, e-posta tekilliği düzeltildi, 2 test (sen):** gerçek MongoDB aynı e-postayı reddeder
  (`DuplicateKeyException`, kişi sayısı 1 kalır); servis alınmış e-postada 409 verir ve Keycloak'a hiç gitmez.
- Kırmızı: index ayarı kapatılınca ikinci kayıt kabul edildi; servisteki e-posta kontrolü kaldırılınca servis testi düştü.
- **Öğrenilenler:**
  - Aynı kural iki yerde: servis kontrolü anlaşılır hata verir ve Keycloak'ta sahipsiz hesap bırakmaz, veritabanındaki
    benzersiz index ise aynı anda gelen iki kaydı yakalar. İkisi de gerekli.
  - `anyString()` `null` ile eşleşmez. `verify(..., never())` içinde `any()` kullanmak daha güvenli, yoksa test yanlış
    sebepten geçebilir.
- **Postman koleksiyonu eklendi** (`postman/`) ve akışın tamamı gateway üzerinden denendi: kayıt 200, sipariş 201, stok 1'den 0'a indi,
  Kafka olayı notification'a ulaştı; token yoksa 401, müşteri ürün ekleyince 403, aynı e-posta 409.
- **Denerken bulunup düzeltilenler:** Keycloak kaydı reddedince 500 dönüyordu (şimdi 409 / 400); rate limiter saniyede 1 istekle
  normal gezinmeyi 429 ile engelliyordu (şimdi 10).
- **Aşama 4 tamamlandı (`contextLoads`):** 7 servisin testi de Docker'daki stack kapalıyken geçiyor (Claude).
  - product, order, user: veritabanını Testcontainers veriyor. Bu üçü ve gateway, config server yerine repodaki gerçek
    ayar dosyasını okuyor.
  - notification: Kafka yerine `spring-cloud-stream-test-binder`; test 64 saniyeden 7 saniyeye indi.
  - configserver ve eureka değişiklik istemedi.
- Kırmızı: `user-service.yml` içinden `keycloak.admin.realm` silinince `user`'ın diğer 8 testi yeşil kaldı, sadece
  `contextLoads` düştü ("Could not resolve placeholder").
- **Öğrenilenler:** `contextLoads` "bu servis açılabiliyor mu?" diye sorar; unit ve slice testler bunu yakalamaz.
- Toplam 49 test (`mvnw verify`, 7 servis).
