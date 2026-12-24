# Grand Aurelia Hotel — Otel Rezervasyon & Operasyon Yönetim Sistemi

Spring Boot 4, PostgreSQL 17 ve duyarlı (responsive) web arayüzü (HTML5 / CSS3 / Vanilla JS) kullanılarak geliştirilmiş; JWT tabanlı rol yetkilendirmesine, eşzamanlılık (overbooking) korumasına ve 6698 sayılı KVKK uyumluluğuna sahip uçtan uca otel rezervasyon ve operasyon yönetim sistemidir.

---

## Temel Özellikler

### 1. Misafir Portalı (`/`, `/oda-detay.html`)
* **Oda Vitrini & Gelişmiş Arama:** Giriş-çıkış tarihine, kişi sayısına, fiyata, oda tipine ve manzaraya göre müsait oda filtreleme; geçmiş tarih ve hatalı aralık engeli.
* **Oda Detay & Dinamik Fiyatlama:** Fotoğraf galerisi ve lightbox, müsaitlik takvimi, olanaklar, sunucu taraflı sezon/hafta sonu/kupon fiyat hesabı (`FiyatlamaServisi`) ve ek hizmet seçimi.
* **Güvenli Rezervasyon & İptal:** PCI-DSS güvenli ödeme seçenekleri (kapıda ödeme, havale/EFT, kart verisi toplamayan 3D Secure test simülasyonu), aktif rezervasyon iptali (otomatik iade/puan geri alma) ve e-posta bildirim kaydı.
* **Doğrulanmış Yorumlar:** Yalnızca konaklanmış odalar için 1–5 yıldız puan ve yorum (SQLi/XSS korumalı ve yönetici yanıtlı).
* **Profilim & KVKK:** İletişim bilgilerini güncelleme, kişisel veri dışa aktarımını JSON olarak indirme (`GET /api/misafir/kvkk-veri-indir`) ve hesabı anonimleştirme (`POST /api/misafir/kvkk-anonimlestir`).

### 2. Resepsiyon / Ön Büro Paneli (`/resepsiyon`)
* **Canlı KPI & Günlük Hareketler:** Doluluk halkası, bugünkü giriş/çıkış sayıları ve oda durumu özeti.
* **Check-in / Check-out İşlemleri:** Tek transaction içinde konaklama kapatma, ödeme kaydı, odayı `temizlikte` durumuna alma ve otomatik temizlik görevlendirmesi.
* **Yeni Rezervasyon, Ek Hizmet & Vardiya/Kasa:** Telefon/yüz yüze rezervasyon kaydı, ek hizmet tanımlama ve konaklamaya ekleme, vardiya açılış/kapanış kasa takibi.
* **Yönetici Gözetim Modu:** Yönetici `/resepsiyon` ekranına geçtiğinde oda durumu güncelleme, onay/iptal, acil check-in/check-out ve KVKK denetim kayıtlı misafir/fatura incelemesi yapabilir; resepsiyona özel kasa/ek hizmet/yeni rezervasyon işlemleri kısıtlıdır.

### 3. Yönetici Kontrol Paneli (`/admin`)
* **Dashboard & Raporlama:** `sp_aylik_rapor` saklı yordamı, Chart.js 4 aylık gelir ve doluluk grafikleri, UTF-8 BOM Excel (CSV) rapor dışa aktarımı.
* **Oda, Görsel & Fiyat Yönetimi:** Oda CRUD, sınırsız ama boyut/içerik doğrulamalı fotoğraf yükleme ve silme, oda tipi taban fiyatları ve çakışma korumalı sezon fiyatları yönetimi.
* **Rezervasyon, Personel & CRM:** Arama/filtreleme, KVKK maskeli/denetim kayıtlı misafir detayları, personel kadrosu ve yetkili giriş hesabı oluşturma (pasif yapılan personel anında giriş kaybeder).
* **Kat Hizmetleri, Stok, Kampanya & Moderasyon:** Temizlik/arıza görev takibi, minibar/otel stok yönetimi, aktif/pasif kampanya kuponları, yorum moderasyonu ve `audit_logs` / e-posta bildirim kayıtları.

---

## Teknoloji Yığını

| Katman | Teknoloji |
| :--- | :--- |
| **Backend** | Java 17, Spring Boot 4.1.2, Spring Security (JWT), Spring Data JPA, Jakarta Bean Validation (`@Valid`) |
| **Veritabanı** | PostgreSQL 17 (`btree_gist` exclusion constraint, `pg_advisory_xact_lock`, views, triggers, stored procedures, JSONB audit log) |
| **Frontend** | HTML5, CSS3 (mobil çekmece menüler, WCAG uyumlu kontrast), Vanilla JavaScript, Chart.js 4 |
| **API Dokümantasyonu** | Springdoc OpenAPI / Swagger UI (varsayılan olarak yalnızca `ROLE_YONETICI`) |

---

## Kurulum ve Çalıştırma

### Ön Koşullar
* Java 17+
* PostgreSQL 17+ (ve `hotel_db` veritabanı)

### Adımlar

1. **Veritabanını Hazırlayın:**
   PostgreSQL üzerinde `hotel_db` veritabanını oluşturun ve `database/scripts/Script.sql` betiğini çalıştırın.
   Uygulama ilk açılışta eksik kolon/kısıt ve `btree_gist` uyumluluk kontrollerini (`VarsayilanVeriYukleyici`) de otomatik uygular.

2. **Yerel Yapılandırmayı Oluşturun:**
   `src/main/resources/application-local.properties.example` dosyasını aynı klasörde `application-local.properties` olarak kopyalayıp kendi yerel değerlerinizi girin (`application-local.properties` `.gitignore` içindedir ve Git'e gönderilmez).

   Desteklenen ortam değişkenleri / özellikler:

   | Özellik / Ortam Değişkeni | Varsayılan | Açıklama |
   | :--- | :--- | :--- |
   | `DB_URL` (`spring.datasource.url`) | `jdbc:postgresql://localhost:5432/hotel_db` | PostgreSQL JDBC adresi |
   | `DB_USERNAME` (`spring.datasource.username`) | `postgres` | Veritabanı kullanıcı adı |
   | `DB_PASSWORD` (`spring.datasource.password`) | *(boş — zorunlu)* | Veritabanı parolası |
   | `JWT_SECRET` (`jwt.secret`) | *(boş — en az 32 karakter)* | JWT imzalama gizli anahtarı (`prod` profilinde zorunlu) |
   | `APP_SEED_ADMIN_USERNAME` | `admin` | Hiç yönetici yoksa oluşturulacak ilk yönetici kullanıcı adı |
   | `APP_SEED_ADMIN_PASSWORD` | *(boş)* | İlk yönetici parolası (veritabanında zaten yönetici varsa kullanılmaz) |
   | `CORS_ALLOWED_ORIGINS` | `http://localhost:8080,http://127.0.0.1:8080,http://localhost:8089` | İzin verilen CORS kaynakları |
   | `APP_SWAGGER_PUBLIC` | `false` | `false` iken Swagger yalnızca `yonetici` rolüne açıktır |
   | `APP_MAIL_ENABLED` / `APP_MAIL_HOST` / `APP_MAIL_PORT` / `APP_MAIL_USERNAME` / `APP_MAIL_PASSWORD` / `APP_MAIL_FROM` | `false` / `smtp.gmail.com` / `587` | Opsiyonel SMTP bildirim ayarları |

3. **Uygulamayı Başlatın:**
   * Windows (PowerShell):
     ```powershell
     .\mvnw.cmd spring-boot:run
     ```
   * Linux / macOS:
     ```bash
     ./mvnw spring-boot:run
     ```

---

## Sayfalar ve Erişim Matrisi

| Sayfa / Uç Nokta | Varsayılan Erişim |
| :--- | :--- |
| `/` (Misafir Vitrini) | Herkese açık |
| `/oda-detay.html?id=<odaId>` | Herkese açık (rezervasyon için giriş gerekir) |
| `/resepsiyon` | `resepsiyon` ve gözetim moduyla `yonetici` |
| `/admin` | Yalnızca `yonetici` |
| `/swagger-ui/index.html` | Yalnızca `yonetici` (`app.swagger.public=false`) |
| `/api/checkout/**`, `/api/konaklamalar/**`, `POST /api/odemeler` | Yalnızca `resepsiyon` |
| `/api/raporlar/**`, `/api/operasyon/**`, `/api/resepsiyon/**`, `/api/personeller/**` | `resepsiyon` ve `yonetici` |
| `/api/yonetici/**` | Yalnızca `yonetici` |

---

## Güvenlik, Eşzamanlılık ve KVKK Özeti
* **Kimlik Doğrulama:** BCrypt şifre hashleme (DB CHECK kısıtıyla zorunlu), JWT doğrulama sırasında aktiflik ve kullanıcı varlığı kontrolü, login/register rate limiting (`429 Too Many Requests`).
* **Girdi Doğrulama & Hata Yönetimi:** Tüm ana isteklerde `@Valid` Request DTO'ları; `@RestControllerAdvice` (`GenelHataYakalayici`) ile PostgreSQL hataları (`23P01`, `23505`, `23503`, `23514`, `P0001`) iç detay sızdırmadan `400`/`409` JSON mesajlarına çevrilir.
* **Eşzamanlı Rezervasyon Koruması:** Uygulama katmanında `FOR UPDATE` / `PESSIMISTIC_WRITE` kilidi, veritabanı katmanında `pg_advisory_xact_lock` + `EXCLUDE USING gist` (`excl_rezervasyon_oda_tarih`).
* **KVKK & PCI-DSS:** Kayıtta açık rıza ve T.C. Kimlik algoritmik kontrolü, personel listelerinde PII maskeleme, açık PII görüntülemede `KVKK_PII_ERISIM` denetim kaydı, ham kart numarası/CVV toplamama.
