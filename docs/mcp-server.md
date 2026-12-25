# MCP server: yapay zekâ asistanı mağazayı nasıl kullanıyor?

`mcp-server`, Claude gibi bir asistanın mağazadaki ürünlere bakabilmesini sağlar. "1000 liranın altında bir klavye var mı?"
diye sorulduğunda asistan tahmin etmez, mağazada arar.

**MCP** (Model Context Protocol), asistanların dış sistemlerdeki araçları bulup çağırması için ortak bir standarttır.
Araçlar bir kez yazılır, MCP destekleyen her asistan kullanabilir.

## Parçalar

```mermaid
flowchart LR
    person([Müşteri]) -->|soru sorar| assistant[Asistan, ör. Claude Code]
    assistant -->|MCP + müşterinin token'ı| mcp[mcp-server :8085]
    mcp -->|HTTP + aynı token| gateway[Gateway :8080]
    gateway --> product[Product :8081]
    product --> db[(PostgreSQL)]
    keycloak[(Keycloak)] -.->|imza anahtarları| mcp
    keycloak -.->|imza anahtarları| gateway
```

## Bir sorunun yolculuğu

```mermaid
sequenceDiagram
    actor P as Müşteri
    participant A as Asistan
    participant M as mcp-server
    participant G as Gateway
    participant S as Product

    A->>M: tools/list (token ile)
    M-->>A: search_products, get_product ve açıklamaları
    P->>A: "1000 liranın altında klavye var mı?"
    Note over A: Açıklamaları okur, search_products'ı seçer
    A->>M: tools/call search_products(keyword: "klavye")
    alt Token yok ya da geçersiz
        M-->>A: 401
    else Token geçerli
        M->>G: GET /api/products/search?keyword=klavye (aynı token)
        Note over G: Token'ı ve rolü kendisi de kontrol eder
        G->>S: isteği iletir
        S-->>G: ürünler
        G-->>M: ürünler
        M-->>A: ad, fiyat, stok, kategori
        Note over A: Fiyata göre kendisi süzer
        A-->>P: Cevap
    end
```

## Araçlar

| Araç | Ne yapar | Gateway isteği |
|---|---|---|
| `search_products` | Adında verilen kelime geçen, stokta olan ürünler; kelime verilmezse hepsi | `GET /api/products/search` |
| `get_product` | Id ile tek ürün; yoksa hangi id'nin bulunamadığını söyler | `GET /api/products/{id}` |

## Neden böyle?

- **Ayrı bir servis.** Asistana özel kod diğer servislere karışmaz; kapatılırsa mağaza çalışmaya devam eder.
- **Doğrudan `product`'a değil, gateway'e gider.** Token ve rol kuralları gateway'de. `product` token kontrol etmediği için ona doğrudan
  gitmek bu kuralları atlamak olurdu.
- **Müşterinin kendi token'ı kullanılır.** mcp-server'ın kendine ait bir yetkisi yok; asistan, müşteri ne görebiliyorsa onu görür.
- **Araçlar sadece okur.** Asistan yanlış anlasa bile sipariş veremez, bir şey silemez.
- **Oturum tutulmaz** (`STATELESS`). Her istek kendi token'ıyla gelir.
- **API anahtarı gerekmez.** Biz yapay zekâyı çağırmıyoruz; asistan bizi çağırıyor.

## Bilinen eksik

Token olduğu gibi gateway'e iletiliyor. MCP standardı bunu önermez, çünkü token mcp-server için üretilmiş olmaz. Doğrusu, Keycloak'tan
**token exchange** ile sadece bu iş için yeni bir token almaktır. Araçlar yalnızca okuduğu ve her şey tek bilgisayarda çalıştığı için şimdilik basit yol seçildi.

## Dene

1. Her şeyi başlat: `docker compose --profile app up -d --build`
2. [Swagger UI](http://localhost:8080/swagger-ui.html)'da **Authorize** ile giriş yap, **Cart and orders → GET /api/cart**'ı çalıştır ve **Curl** kutusundaki kopyala simgesine bas.
   Kopyalanan metinde token'ın var: şifre gibidir, kimseyle paylaşma. 5 dakika geçerlidir.
3. Claude Code'a tanıt. PowerShell'de bu komut token'ı panodan kendisi bulur; komutu kopyalarsan panodaki token silinir, o yüzden 2. adımdan önce
   terminale yapıştırıp hazır tut:

   ```powershell
   claude mcp add --transport http shop http://localhost:8085/mcp --header "Authorization: Bearer $([regex]::Match((Get-Clipboard -Raw), 'eyJ[\w.-]+').Value)"
   ```

   Başka bir kabukta `Bearer`'dan sonrasına token'ı elle yapıştır.
4. `claude mcp list` komutunda `shop` bağlı görünmeli. Sonra `claude` ile aç ve sor: "shop mağazasında iphone var mı, en ucuzu hangisi?"

401 alırsan token'ın süresi dolmuştur: `claude mcp remove shop` ile kaldırıp 2. adımdan tekrarla.

Yapay zekâ hesabı olmadan denemek için MCP Inspector kullanılabilir (Node.js gerekir): `npx @modelcontextprotocol/inspector`. Transport olarak
**Streamable HTTP**, adres olarak `http://localhost:8085/mcp` seçilir ve aynı `Authorization` başlığı eklenir.
