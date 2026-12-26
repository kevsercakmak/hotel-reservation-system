package com.hotel.reservation.controller;

import com.hotel.reservation.dto.SezonFiyatiIstegi;
import com.hotel.reservation.service.EpostaBildirimServisi;
import com.hotel.reservation.service.TemizlikOtomasyonServisi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.*;
import javax.imageio.ImageIO;

@RestController
@RequestMapping("/api/yonetici")
public class YoneticiOperasyonDenetleyici {

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024; // 10 MB
    private static final Set<String> IZINLI_KATEGORILER = Set.of(
            "genel_gorunum", "yatak_odasi", "banyo", "lavabo", "balkon_manzara", "giris");

    @PersistenceContext
    private EntityManager entityManager;

    private final TemizlikOtomasyonServisi temizlikOtomasyonService;
    private final EpostaBildirimServisi emailBildirimService;

    public YoneticiOperasyonDenetleyici(TemizlikOtomasyonServisi temizlikOtomasyonService,
                                    EpostaBildirimServisi emailBildirimService) {
        this.temizlikOtomasyonService = temizlikOtomasyonService;
        this.emailBildirimService = emailBildirimService;
    }

    private static final Set<String> IZINLI_TURLER = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final Set<String> GECERLI_ODA_DURUMLARI = Set.of("bos", "dolu", "temizlikte", "bakimda");
    private static final Set<String> GECERLI_REZ_DURUMLARI = Set.of("beklemede", "onayli", "aktif", "iptal", "tamamlandi");
    private static final Set<String> GECERLI_GOREVLER = Set.of("resepsiyon", "kat_gorevlisi", "temizlik", "teknik", "mutfak", "yonetici");

    // 1. ODA GÖRSELİ YÜKLEME (Boyut + Magic-Byte / ImageIO doğrulamalı)
    @PostMapping("/odalar/{odaId}/gorsel")
    @Transactional
    public ResponseEntity<Object> odaGorseliYukle(
            @PathVariable Long odaId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "genel_gorunum") String kategori,
            Authentication auth) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Lütfen bir görsel dosyası seçin.");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Görsel boyutu en fazla 10 MB olabilir.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !IZINLI_TURLER.contains(contentType.toLowerCase(Locale.ENGLISH))) {
            throw new IllegalArgumentException("Geçersiz dosya türü. Sadece JPG, PNG, WEBP veya GIF yüklenebilir.");
        }
        String temizKategori = kategori != null ? kategori.trim().toLowerCase(Locale.ENGLISH) : "genel_gorunum";
        if (!IZINLI_KATEGORILER.contains(temizKategori)) {
            temizKategori = "genel_gorunum";
        }

        Number odaVar = (Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM oda WHERE id = :id")
                .setParameter("id", odaId)
                .getSingleResult();
        if (odaVar.longValue() == 0) {
            throw new NoSuchElementException("Oda bulunamadı: #" + odaId);
        }

        Path hedefYol = null;
        try {
            byte[] bytes = file.getBytes();
            String ctLower = contentType.toLowerCase(Locale.ENGLISH);
            if (!gecerliGorselIcerigiMi(bytes, ctLower)) {
                throw new IllegalArgumentException("Dosya içeriği geçerli bir görsel değil (bozuk veya desteklenmeyen format).");
            }

            String uzanti = ctLower.equals("image/png") ? ".png"
                    : (ctLower.equals("image/webp") ? ".webp" : (ctLower.equals("image/gif") ? ".gif" : ".jpg"));
            String dosyaAdi = "oda_" + odaId + "_" + UUID.randomUUID().toString().substring(0, 8) + uzanti;
            Path uploadDir = Paths.get("src/main/resources/static/uploads").toAbsolutePath().normalize();
            Files.createDirectories(uploadDir);
            hedefYol = uploadDir.resolve(dosyaAdi).normalize();
            if (!hedefYol.startsWith(uploadDir)) {
                throw new IllegalArgumentException("Geçersiz dosya yolu.");
            }
            Files.write(hedefYol, bytes);

            String url = "/uploads/" + dosyaAdi;
            entityManager.createNativeQuery(
                    "INSERT INTO oda_gorselleri (oda_id, url, kategori, sira) VALUES (:odaId, :url, :kat, 1)")
                    .setParameter("odaId", odaId)
                    .setParameter("url", url)
                    .setParameter("kat", temizKategori)
                    .executeUpdate();

            logKaydet(auth, "GORSEL_YUKLEME", "Oda ID #" + odaId + " için " + temizKategori + " görseli yüklendi.");
            return new ResponseEntity<>(Map.of("url", url, "mesaj", "Görsel başarıyla yüklendi."), HttpStatus.CREATED);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception e) {
            if (hedefYol != null) {
                try { Files.deleteIfExists(hedefYol); } catch (Exception ignored) {}
            }
            throw new IllegalStateException("Görsel kaydedilemedi. Lütfen tekrar deneyin.");
        }
    }

    private boolean gecerliGorselIcerigiMi(byte[] bytes, String contentType) {
        if (bytes == null || bytes.length < 12) return false;
        if ("image/webp".equals(contentType)) {
            return bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            return img != null && img.getWidth() > 0 && img.getHeight() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    // 2. ODA DETAY & DURUM GÜNCELLEME (Sadece gönderilen alanları günceller, mevcutları korur)
    @PutMapping("/odalar/{id}/detay-guncelle")
    @Transactional
    public ResponseEntity<Object> odaDetayGuncelle(@PathVariable Long id, @RequestBody Map<String, Object> req, Authentication auth) {
        String durum = req.get("durum") != null ? req.get("durum").toString().trim().toLowerCase(Locale.ENGLISH) : null;
        if (durum != null && !GECERLI_ODA_DURUMLARI.contains(durum)) {
            throw new IllegalArgumentException("Geçersiz oda durumu: " + durum);
        }

        Integer metrekare = req.get("metrekare") != null && !req.get("metrekare").toString().isBlank()
                ? Integer.parseInt(req.get("metrekare").toString()) : null;
        if (metrekare != null && metrekare <= 0) {
            throw new IllegalArgumentException("Metrekare 0'dan büyük olmalıdır.");
        }
        String yatakTipi = req.get("yatakTipi") != null ? req.get("yatakTipi").toString().trim() : null;
        String manzara = req.get("manzara") != null ? req.get("manzara").toString().trim() : null;
        String aciklama = req.get("aciklama") != null ? req.get("aciklama").toString().trim() : null;

        int updated = entityManager.createNativeQuery(
                "UPDATE oda SET " +
                "durum = COALESCE(:durum, durum), " +
                "metrekare = COALESCE(:m2, metrekare), " +
                "yatak_tipi = COALESCE(:yatak, yatak_tipi), " +
                "manzara = COALESCE(:manzara, manzara), " +
                "aciklama = COALESCE(:aciklama, aciklama) " +
                "WHERE id = :id")
                .setParameter("durum", durum)
                .setParameter("m2", metrekare)
                .setParameter("yatak", yatakTipi)
                .setParameter("manzara", manzara)
                .setParameter("aciklama", aciklama)
                .setParameter("id", id)
                .executeUpdate();

        if (updated == 0) {
            throw new NoSuchElementException("Oda bulunamadı: #" + id);
        }

        logKaydet(auth, "ODA_GUNCELLEME", "Oda ID #" + id + " güncellendi" + (durum != null ? " (Durum: " + durum + ")" : ""));
        return ResponseEntity.ok(Map.of("mesaj", "Oda bilgileri güncellendi."));
    }

    // 2b. ODA GÖRSELLERİ LİSTELEME & SİLME
    @SuppressWarnings("unchecked")
    @GetMapping("/odalar/{odaId}/gorseller")
    public ResponseEntity<List<Object>> odaGorselleriniGetir(@PathVariable Long odaId) {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, url, kategori, sira FROM oda_gorselleri WHERE oda_id = :oid ORDER BY sira ASC, id ASC")
                .setParameter("oid", odaId)
                .getResultList();
        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("url", r[1]);
            m.put("kategori", r[2]);
            m.put("sira", r[3]);
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @SuppressWarnings("unchecked")
    @DeleteMapping("/gorseller/{gorselId}")
    @Transactional
    public ResponseEntity<Object> gorselSil(@PathVariable Long gorselId, Authentication auth) {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT url, oda_id FROM oda_gorselleri WHERE id = :id")
                .setParameter("id", gorselId)
                .getResultList();
        if (rows.isEmpty()) {
            throw new NoSuchElementException("Görsel bulunamadı: #" + gorselId);
        }
        String url = rows.get(0)[0] != null ? rows.get(0)[0].toString() : "";
        Object odaId = rows.get(0)[1];

        entityManager.createNativeQuery("DELETE FROM oda_gorselleri WHERE id = :id")
                .setParameter("id", gorselId)
                .executeUpdate();

        if (url.startsWith("/uploads/")) {
            try {
                Path uploadDir = Paths.get("src/main/resources/static/uploads").toAbsolutePath().normalize();
                String fileName = url.substring("/uploads/".length());
                Path target = uploadDir.resolve(fileName).normalize();
                if (target.startsWith(uploadDir)) {
                    Files.deleteIfExists(target);
                }
            } catch (Exception ignored) {
            }
        }

        logKaydet(auth, "GORSEL_SILME", "Görsel #" + gorselId + " silindi (Oda ID #" + odaId + ")");
        return ResponseEntity.ok(Map.of("mesaj", "Görsel silindi."));
    }

    // 2c. ODA TİPİ TABAN FİYAT / KAPASİTE GÜNCELLEME
    @PutMapping("/oda-tipleri/{id}")
    @Transactional
    public ResponseEntity<Object> odaTipiGuncelle(@PathVariable Long id, @RequestBody Map<String, Object> req, Authentication auth) {
        BigDecimal temelFiyat = req.get("temelFiyat") != null && !req.get("temelFiyat").toString().isBlank()
                ? new BigDecimal(req.get("temelFiyat").toString()) : null;
        if (temelFiyat != null && temelFiyat.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Taban fiyat 0'dan büyük olmalıdır.");
        }
        Integer kapasite = req.get("kapasite") != null && !req.get("kapasite").toString().isBlank()
                ? Integer.parseInt(req.get("kapasite").toString()) : null;
        if (kapasite != null && kapasite <= 0) {
            throw new IllegalArgumentException("Kapasite en az 1 olmalıdır.");
        }
        String aciklama = req.get("aciklama") != null ? req.get("aciklama").toString().trim() : null;

        int updated = entityManager.createNativeQuery(
                "UPDATE odatipi SET " +
                "temel_fiyat = COALESCE(:fiyat, temel_fiyat), " +
                "kapasite = COALESCE(:kap, kapasite), " +
                "aciklama = COALESCE(:acik, aciklama) " +
                "WHERE id = :id")
                .setParameter("fiyat", temelFiyat)
                .setParameter("kap", kapasite)
                .setParameter("acik", aciklama)
                .setParameter("id", id)
                .executeUpdate();
        if (updated == 0) {
            throw new NoSuchElementException("Oda tipi bulunamadı: #" + id);
        }
        logKaydet(auth, "ODA_TIPI_GUNCELLEME", "Oda tipi #" + id + " güncellendi (Fiyat: " + temelFiyat + ")");
        return ResponseEntity.ok(Map.of("mesaj", "Oda tipi bilgileri güncellendi."));
    }

    // 2d. SEZON FİYATLARI YÖNETİMİ
    @SuppressWarnings("unchecked")
    @GetMapping("/sezon-fiyatlari")
    public ResponseEntity<List<Object>> sezonFiyatlariGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT s.id, s.oda_tipi_id, t.tip_adi, s.baslangic_tarihi, s.bitis_tarihi, s.gecelik_fiyat " +
                "FROM sezonfiyati s JOIN odatipi t ON t.id = s.oda_tipi_id " +
                "ORDER BY s.baslangic_tarihi DESC, s.id DESC")
                .getResultList();
        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("odaTipiId", r[1]);
            m.put("tipAdi", r[2]);
            m.put("baslangicTarihi", r[3] != null ? r[3].toString() : "");
            m.put("bitisTarihi", r[4] != null ? r[4].toString() : "");
            m.put("gecelikFiyat", r[5]);
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @PostMapping("/sezon-fiyatlari")
    @Transactional
    public ResponseEntity<Object> sezonFiyatiEkle(@Valid @RequestBody SezonFiyatiIstegi req, Authentication auth) {
        if (req == null || req.getOdaTipiId() == null || req.getBaslangicTarihi() == null
                || req.getBitisTarihi() == null || req.getGecelikFiyat() == null) {
            throw new IllegalArgumentException("Oda tipi, başlangıç tarihi, bitiş tarihi ve gecelik fiyat zorunludur.");
        }
        Long odaTipiId = req.getOdaTipiId();
        LocalDate bas = req.getBaslangicTarihi();
        LocalDate bit = req.getBitisTarihi();
        BigDecimal fiyat = req.getGecelikFiyat();

        if (bit.isBefore(bas)) {
            throw new IllegalArgumentException("Sezon bitiş tarihi başlangıç tarihinden önce olamaz.");
        }
        if (fiyat.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Sezon gecelik fiyatı 0'dan büyük olmalıdır.");
        }

        Number yeniId = (Number) entityManager.createNativeQuery(
                "INSERT INTO sezonfiyati (oda_tipi_id, baslangic_tarihi, bitis_tarihi, gecelik_fiyat) " +
                "VALUES (:tid, :bas, :bit, :fiyat) RETURNING id")
                .setParameter("tid", odaTipiId)
                .setParameter("bas", bas)
                .setParameter("bit", bit)
                .setParameter("fiyat", fiyat)
                .getSingleResult();

        logKaydet(auth, "SEZON_FIYATI_EKLEME", "Oda tipi #" + odaTipiId + " (" + bas + " - " + bit + "): " + fiyat + " TL");
        return new ResponseEntity<>(Map.of("id", yeniId, "mesaj", "Sezon fiyatı eklendi."), HttpStatus.CREATED);
    }

    @DeleteMapping("/sezon-fiyatlari/{id}")
    @Transactional
    public ResponseEntity<Object> sezonFiyatiSil(@PathVariable Long id, Authentication auth) {
        int deleted = entityManager.createNativeQuery("DELETE FROM sezonfiyati WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();
        if (deleted == 0) {
            throw new NoSuchElementException("Sezon fiyatı kaydı bulunamadı: #" + id);
        }
        logKaydet(auth, "SEZON_FIYATI_SILME", "Sezon fiyatı #" + id + " silindi.");
        return ResponseEntity.ok(Map.of("mesaj", "Sezon fiyatı silindi."));
    }

    // 3. PERSONEL YÖNETİMİ (Listeleme, Ekleme, Düzenleme, Pasif Yapma)
    @SuppressWarnings("unchecked")
    @GetMapping("/personeller-detay")
    public ResponseEntity<List<Object>> personelleriGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT p.id, p.ad, p.soyad, p.gorev, COALESCE(p.telefon, '-'), COALESCE(p.vardiya, '08:00 - 16:00'), " +
                "COALESCE(p.maas, 28000), p.ise_giris_tarihi, COALESCE(p.aktif, true), " +
                "EXISTS (SELECT 1 FROM kullanici k WHERE k.personel_id = p.id) AS hesap_var " +
                "FROM personel p ORDER BY p.aktif DESC, p.id ASC")
                .getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("ad", r[1]);
            m.put("soyad", r[2]);
            m.put("gorev", r[3]);
            m.put("telefon", r[4]);
            m.put("vardiya", r[5]);
            m.put("maas", r[6]);
            m.put("iseGirisTarihi", r[7] != null ? r[7].toString() : "");
            m.put("aktif", r[8]);
            m.put("hesapVar", r[9]);
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @PostMapping("/personeller-detay")
    @Transactional
    public ResponseEntity<Object> personelEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        if (req.get("ad") == null || req.get("soyad") == null || req.get("gorev") == null) {
            throw new IllegalArgumentException("Ad, soyad ve görev alanları zorunludur.");
        }
        String ad = req.get("ad").toString().trim();
        String soyad = req.get("soyad").toString().trim();
        String gorev = req.get("gorev").toString().trim().toLowerCase(Locale.ENGLISH);
        if (ad.isBlank() || soyad.isBlank()) {
            throw new IllegalArgumentException("Ad ve soyad boş bırakılamaz.");
        }
        if (!GECERLI_GOREVLER.contains(gorev)) {
            throw new IllegalArgumentException("Geçersiz görev: " + gorev);
        }
        String telefon = req.get("telefon") != null ? req.get("telefon").toString().trim() : "-";
        String vardiya = req.get("vardiya") != null ? req.get("vardiya").toString().trim() : "08:00 - 16:00";
        BigDecimal maas = req.get("maas") != null ? new BigDecimal(req.get("maas").toString()) : new BigDecimal("28000");
        if (maas.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Maaş negatif olamaz.");
        }
        LocalDate iseGirisTarihi = LocalDate.now();
        if (req.get("iseGirisTarihi") != null && !req.get("iseGirisTarihi").toString().isBlank()) {
            iseGirisTarihi = LocalDate.parse(req.get("iseGirisTarihi").toString().trim());
        }

        entityManager.createNativeQuery(
                "INSERT INTO personel (ad, soyad, gorev, telefon, vardiya, maas, ise_giris_tarihi, aktif) " +
                "VALUES (:ad, :soyad, :gorev, :tel, :vardiya, :maas, :tarih, true)")
                .setParameter("ad", ad)
                .setParameter("soyad", soyad)
                .setParameter("gorev", gorev)
                .setParameter("tel", telefon)
                .setParameter("vardiya", vardiya)
                .setParameter("maas", maas)
                .setParameter("tarih", iseGirisTarihi)
                .executeUpdate();

        logKaydet(auth, "PERSONEL_EKLEME", ad + " " + soyad + " (" + gorev + ") eklendi.");
        return new ResponseEntity<>(Map.of("mesaj", "Personel kaydedildi."), HttpStatus.CREATED);
    }

    @SuppressWarnings("unchecked")
    @PutMapping("/personeller-detay/{id}/durum")
    @Transactional
    public ResponseEntity<Object> personelPasifAktif(@PathVariable Long id, Authentication auth) {
        if (auth != null && auth.getName() != null) {
            List<Object> ownPers = entityManager.createNativeQuery(
                    "SELECT personel_id FROM kullanici WHERE kullanici_adi = :k")
                    .setParameter("k", auth.getName())
                    .getResultList();
            if (!ownPers.isEmpty() && ownPers.get(0) != null
                    && ((Number) ownPers.get(0)).longValue() == id) {
                throw new IllegalStateException("Kendi aktif yönetici hesabınızı pasif yapamazsınız.");
            }
        }
        int updated = entityManager.createNativeQuery(
                "UPDATE personel SET aktif = NOT COALESCE(aktif, true) WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();
        if (updated == 0) {
            throw new NoSuchElementException("Personel bulunamadı: #" + id);
        }

        logKaydet(auth, "PERSONEL_DURUM", "Personel ID #" + id + " aktif/pasif durumu değiştirildi.");
        return ResponseEntity.ok(Map.of("mesaj", "Personel durumu güncellendi."));
    }

    // 4. REZERVASYON YÖNETİMİ (Arama / Filtreleme Destekli; Check-in / Check-out Resepsiyon/Gözetim panelindedir)
    @SuppressWarnings("unchecked")
    @GetMapping("/rezervasyonlar")
    public ResponseEntity<List<Object>> tumRezervasyonlar(
            @RequestParam(required = false, defaultValue = "ALL") String durum,
            @RequestParam(required = false, defaultValue = "") String q,
            @RequestParam(required = false, defaultValue = "") String tarih) {
        StringBuilder sql = new StringBuilder(
                "SELECT r.id, TRIM(m.ad || ' ' || COALESCE(m.soyad, '')), o.oda_numarasi, r.oda_id, r.giris_tarihi, r.cikis_tarihi, " +
                "r.kisi_sayisi, r.toplam_tutar, r.durum, TO_CHAR(r.olusturma_tarihi, 'YYYY-MM-DD HH24:MI') " +
                "FROM rezervasyon r " +
                "JOIN misafir m ON r.misafir_id = m.id " +
                "JOIN oda o ON r.oda_id = o.id " +
                "WHERE 1=1 "
        );
        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            sql.append("AND r.durum = :durum ");
        }
        if (q != null && !q.isBlank()) {
            sql.append("AND (LOWER(m.ad || ' ' || m.soyad) LIKE :q OR LOWER(o.oda_numarasi) LIKE :q OR CAST(r.id AS TEXT) LIKE :q) ");
        }
        if (tarih != null && !tarih.isBlank()) {
            sql.append("AND r.giris_tarihi <= :tarih AND r.cikis_tarihi >= :tarih ");
        }
        sql.append("ORDER BY r.id DESC LIMIT 80");

        var query = entityManager.createNativeQuery(sql.toString());
        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            query.setParameter("durum", durum.trim().toLowerCase(Locale.ENGLISH));
        }
        if (q != null && !q.isBlank()) {
            query.setParameter("q", "%" + q.trim().toLowerCase(Locale.ENGLISH) + "%");
        }
        if (tarih != null && !tarih.isBlank()) {
            query.setParameter("tarih", LocalDate.parse(tarih.trim()));
        }

        List<Object[]> rows = query.getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("misafirAdSoyad", r[1]);
            m.put("odaNumarasi", r[2]);
            m.put("odaId", r[3]);
            m.put("girisTarihi", r[4].toString());
            m.put("cikisTarihi", r[5].toString());
            m.put("kisiSayisi", r[6]);
            m.put("toplamTutar", r[7]);
            m.put("durum", r[8]);
            m.put("olusturmaTarihi", r[9] != null ? r[9].toString() : "");
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @SuppressWarnings("unchecked")
    @PutMapping("/rezervasyonlar/{id}/durum")
    @Transactional
    public ResponseEntity<Object> rezervasyonDurumGuncelle(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            Authentication auth) {

        String yeniDurum = body.get("durum") != null ? body.get("durum").trim().toLowerCase(Locale.ENGLISH) : "";
        if ("aktif".equals(yeniDurum) || "tamamlandi".equals(yeniDurum)) {
            throw new IllegalStateException("Check-in ve Check-out işlemleri yalnızca Resepsiyon panelinden yapılabilir.");
        }
        if (!Set.of("beklemede", "onayli", "iptal").contains(yeniDurum)) {
            throw new IllegalArgumentException("Geçersiz rezervasyon durumu: " + yeniDurum);
        }

        List<Object[]> mevcutRows = entityManager.createNativeQuery(
                "SELECT durum, misafir_id FROM rezervasyon WHERE id = :id")
                .setParameter("id", id)
                .getResultList();
        if (mevcutRows.isEmpty()) {
            throw new NoSuchElementException("Rezervasyon bulunamadı: #" + id);
        }
        String mevcutDurum = String.valueOf(mevcutRows.get(0)[0]);
        Long misafirId = mevcutRows.get(0)[1] != null ? ((Number) mevcutRows.get(0)[1]).longValue() : null;

        if ("aktif".equalsIgnoreCase(mevcutDurum) || "tamamlandi".equalsIgnoreCase(mevcutDurum)) {
            throw new IllegalStateException("Aktif veya tamamlanmış bir konaklamanın rezervasyon durumu değiştirilemez.");
        }
        if ("iptal".equalsIgnoreCase(mevcutDurum) && !"iptal".equals(yeniDurum)) {
            throw new IllegalStateException("İptal edilmiş bir rezervasyon yeniden aktifleştirilemez.");
        }

        entityManager.createNativeQuery("UPDATE rezervasyon SET durum = :durum WHERE id = :id")
                .setParameter("durum", yeniDurum)
                .setParameter("id", id)
                .executeUpdate();

        if ("onayli".equals(yeniDurum)) {
            emailBildirimService.rezervasyonBildirimiGonder(id, "Rezervasyonunuz Onaylandı", "Konaklamanız için sabırsızlanıyoruz.");
        } else if ("iptal".equals(yeniDurum)) {
            int iade = entityManager.createNativeQuery(
                    "UPDATE odemeler SET durum = 'iade_edildi' WHERE rezervasyon_id = :id AND durum = 'odendi'")
                    .setParameter("id", id).executeUpdate();
            entityManager.createNativeQuery(
                    "UPDATE odemeler SET durum = 'iptal' WHERE rezervasyon_id = :id AND durum = 'bekliyor'")
                    .setParameter("id", id).executeUpdate();
            if (iade > 0 && misafirId != null) {
                entityManager.createNativeQuery(
                        "UPDATE misafir SET sadakat_puani = GREATEST(COALESCE(sadakat_puani, 0) - 50, 0) WHERE id = :mid")
                        .setParameter("mid", misafirId).executeUpdate();
            }
            emailBildirimService.rezervasyonBildirimiGonder(id, "Rezervasyonunuz İptal Edildi", null);
        }

        logKaydet(auth, "REZERVASYON_DURUM", "Rezervasyon #" + id + ": " + mevcutDurum + " -> " + yeniDurum);
        return ResponseEntity.ok(Map.of("mesaj", "Rezervasyon durumu güncellendi: " + yeniDurum));
    }

    // 5. DENETİM KAYITLARI (AUDIT LOGS)
    @SuppressWarnings("unchecked")
    @GetMapping("/audit-logs")
    public ResponseEntity<List<Object>> denetimKayitlari() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, kim, ne_yapti, detay, ne_zaman FROM audit_logs ORDER BY id DESC LIMIT 50")
                .getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("kim", r[1]);
            m.put("neYapti", r[2]);
            m.put("detay", r[3]);
            m.put("neZaman", r[4] != null ? r[4].toString() : "");
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    private void logKaydet(Authentication auth, String islem, String detay) {
        String kim = (auth != null) ? auth.getName() : "system";
        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, :islem, :detay)")
                .setParameter("kim", kim)
                .setParameter("islem", islem)
                .setParameter("detay", detay)
                .executeUpdate();
    }
}
