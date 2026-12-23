# Grand Aurelia Hotel — Otel Rezervasyon & Operasyon Yönetim Sistemi

Spring Boot, PostgreSQL ve modern web arayüzü (HTML5 / CSS3 / Vanilla JS) kullanılarak geliştirilmiş; rol bazlı yetkilendirmeye (JWT) sahip uçtan uca otel rezervasyon ve operasyon yönetim sistemidir.

---

## Temel Özellikler

### 1. Misafir (Kullanıcı) Deneyimi
* **Oda Vitrini & Filtreleme:** Oda tipine (*Standart, Deluxe, Suit*) ve müsaitlik durumuna göre filtreleme, oda görselleri, kapasite ve gecelik fiyat detayları.
* **Anlık Rezervasyon & Tutar Hesabı:** Giriş-çıkış tarihine göre otomatik gece sayısı ve toplam konaklama tutarı hesaplama; veritabanı trigger koruması ile tarih çakışmalarını engelleme.
* **Rezervasyon Geçmişi & İptal:** Aktif ve geçmiş rezervasyonları listeleme, bekleyen/onaylı rezervasyonları tek tıkla iptal etme.
* **Otel Değerlendirme & Puanlama:** Konaklama sonrası 1–5 yıldız aralığında puan ve yorum paylaşma, canlı ortalama otel puanı görüntüleme.

### 2. Yönetici & Operasyon Kontrol Merkezi
* **Finansal & Doluluk Raporları:** PostgreSQL `sp_aylik_rapor(yil, ay)` saklı yordamı (Stored Procedure) üzerinden aylık toplam rezervasyon, toplam gelir ve doluluk oranı analizi.
* **Operasyonel Görünümler (Views):** `vw_bugun_giris_cikis` ile günlük check-in/check-out hareketleri ve `vw_oda_temizlik_durumu` ile kat bazlı temizlik takibi.
* **Oda & Personel Yönetimi:** Yeni oda tanımlama/silme ve otel personel kadrosu yönetimi.

### 3. Güvenlik ve Veritabanı Mimarisi
* **JWT & Rol Bazlı Erişim Kontrolü:** `misafir`, `resepsiyon` ve `yonetici` rolleri için Spring Security katmanında uç nokta bazlı yetkilendirme.
* **Veritabanı Bütünlüğü:** `chk_kullanici_baglanti` kontrol kısıtı, tarih çakışma önleyici triggerlar ve global hata yakalayıcı (`@RestControllerAdvice`) ile anlamlı API hata yanıtları.

---

## Teknoloji Yığını

| Katman | Teknoloji |
| :--- | :--- |
| **Backend** | Java 17+, Spring Boot, Spring Security (JWT), Spring Data JPA |
| **Veritabanı** | PostgreSQL (Views, Stored Procedures, Triggers, Check Constraints) |
| **Frontend** | HTML5, CSS3 (Responsive Grid/Flexbox), Vanilla JavaScript (Fetch API) |
| **API Dokümantasyonu** | OpenAPI / Swagger UI |

---

## Kurulum ve Çalıştırma

1. **Veritabanını Hazırlayın:**
   PostgreSQL üzerinde `hotel_db` veritabanını oluşturup `database/scripts/Script.sql` dosyasını çalıştırın.
2. **Yerel Yapılandırmayı Oluşturun:**
   `src/main/resources/application-local.properties.example` dosyasını `application-local.properties` olarak kopyalayıp `DB_PASSWORD` (ve isteğe bağlı `jwt.secret`) değerini ayarlayın.
3. **Uygulamayı Başlatın:**
   ```bash
   ./mvnw clean spring-boot:run
   ```
4. **Arayüzler:**
   * Misafir Vitrini: `http://localhost:8080/`
   * Resepsiyon Paneli: `http://localhost:8080/resepsiyon`
   * Yönetici Paneli: `http://localhost:8080/admin`
   * Swagger UI: `http://localhost:8080/swagger-ui.html`
5. **Yönetici ve Resepsiyon Hesapları:**
   * İlk açılışta sistemde hiç yönetici yoksa varsayılan olarak `zeynep_admin` / `admin123` oluşturulur.
   * Resepsiyon hesapları Yönetici Paneli → **Personel & Vardiya → Resepsiyon / Yönetici Giriş Hesabı Oluştur** ekranından oluşturulur.