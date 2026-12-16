package com.hotel.reservation.controller;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/yonetici")
@CrossOrigin(origins = "*")
public class AdminOperasyonController {

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> IZINLI_TURLER = Set.of("image/jpeg", "image/png", "image/webp");
    private static final long MAX_DOSYA_BOYUTU = 5L * 1024 * 1024; // 5 MB

    // 1. GÜVENLİ ODA GÖRSELİ YÜKLEME (Dosya türü ve boyut kontrollü)
    @PostMapping("/odalar/{odaId}/gorsel")
    @Transactional
    public ResponseEntity<Object> odaGorseliYukle(
            @PathVariable Long odaId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "genel_gorunum") String kategori,
            Authentication auth) {

        if (file == null || file.isEmpty()) {
            throw new RuntimeException("Lütfen bir görsel dosyası seçin.");
        }
        if (file.getSize() > MAX_DOSYA_BOYUTU) {
            throw new RuntimeException("Dosya boyutu 5 MB sınırını aşamaz.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !IZINLI_TURLER.contains(contentType.toLowerCase())) {
            throw new RuntimeException("Geçersiz dosya türü. Sadece JPG, PNG ve WEBP yüklenebilir.");
        }

        try {
            String uzanti = contentType.equals("image/png") ? ".png" : (contentType.equals("image/webp") ? ".webp" : ".jpg");
            String dosyaAdi = "oda_" + odaId + "_" + UUID.randomUUID().toString().substring(0, 8) + uzanti;
            Path uploadDir = Paths.get("src/main/resources/static/uploads");
            Files.createDirectories(uploadDir);
            Files.write(uploadDir.resolve(dosyaAdi), file.getBytes());

            String url = "/uploads/" + dosyaAdi;
            entityManager.createNativeQuery(
                    "INSERT INTO oda_gorselleri (oda_id, url, kategori, sira) VALUES (:odaId, :url, :kat, 1)")
                    .setParameter("odaId", odaId)
                    .setParameter("url", url)
                    .setParameter("kat", kategori)
                    .executeUpdate();

            logKaydet(auth, "GORSEL_YUKLEME", "Oda ID #" + odaId + " için " + kategori + " görseli yüklendi.");
            return new ResponseEntity<>(Map.of("url", url, "mesaj", "Görsel başarıyla yüklendi."), HttpStatus.CREATED);
        } catch (Exception e) {
            throw new RuntimeException("Görsel yüklenirken hata oluştu: " + e.getMessage());
        }
    }

    // 2. ODA DETAY & DURUM GÜNCELLEME
    @PutMapping("/odalar/{id}/detay-guncelle")
    @Transactional
    public ResponseEntity<Object> odaDetayGuncelle(@PathVariable Long id, @RequestBody Map<String, Object> req, Authentication auth) {
        String durum = req.get("durum").toString();
        int metrekare = Integer.parseInt(req.get("metrekare").toString());
        String yatakTipi = req.get("yatakTipi").toString();
        String manzara = req.get("manzara").toString();

        entityManager.createNativeQuery(
                "UPDATE oda SET durum = :durum, metrekare = :m2, yatak_tipi = :yatak, manzara = :manzara WHERE id = :id")
                .setParameter("durum", durum)
                .setParameter("m2", metrekare)
                .setParameter("yatak", yatakTipi)
                .setParameter("manzara", manzara)
                .setParameter("id", id)
                .executeUpdate();

        logKaydet(auth, "ODA_GUNCELLEME", "Oda ID #" + id + " güncellendi (Durum: " + durum + ")");
        return ResponseEntity.ok(Map.of("mesaj", "Oda bilgileri güncellendi."));
    }

    // 3. PERSONEL YÖNETİMİ (Listeleme, Ekleme, Düzenleme, Pasif Yapma)
    @SuppressWarnings("unchecked")
    @GetMapping("/personeller-detay")
    public ResponseEntity<List<Object>> personelleriGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, ad, soyad, gorev, COALESCE(telefon, '-'), COALESCE(vardiya, '08:00 - 16:00'), " +
                "COALESCE(maas, 28000), ise_giris_tarihi, COALESCE(aktif, true) " +
                "FROM personel ORDER BY aktif DESC, id ASC")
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
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @PostMapping("/personeller-detay")
    @Transactional
    public ResponseEntity<Object> personelEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        String ad = req.get("ad").toString().trim();
        String soyad = req.get("soyad").toString().trim();
        String gorev = req.get("gorev").toString().trim();
        String telefon = req.get("telefon") != null ? req.get("telefon").toString().trim() : "-";
        String vardiya = req.get("vardiya") != null ? req.get("vardiya").toString().trim() : "08:00 - 16:00";
        BigDecimal maas = req.get("maas") != null ? new BigDecimal(req.get("maas").toString()) : new BigDecimal("28000");

        entityManager.createNativeQuery(
                "INSERT INTO personel (ad, soyad, gorev, telefon, vardiya, maas, ise_giris_tarihi, aktif) " +
                "VALUES (:ad, :soyad, :gorev, :tel, :vardiya, :maas, :tarih, true)")
                .setParameter("ad", ad)
                .setParameter("soyad", soyad)
                .setParameter("gorev", gorev)
                .setParameter("tel", telefon)
                .setParameter("vardiya", vardiya)
                .setParameter("maas", maas)
                .setParameter("tarih", LocalDate.now())
                .executeUpdate();

        logKaydet(auth, "PERSONEL_EKLEME", ad + " " + soyad + " (" + gorev + ") eklendi.");
        return new ResponseEntity<>(Map.of("mesaj", "Personel kaydedildi."), HttpStatus.CREATED);
    }

    @PutMapping("/personeller-detay/{id}/durum")
    @Transactional
    public ResponseEntity<Object> personelPasifAktif(@PathVariable Long id, Authentication auth) {
        entityManager.createNativeQuery(
                "UPDATE personel SET aktif = NOT COALESCE(aktif, true) WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();

        logKaydet(auth, "PERSONEL_DURUM", "Personel ID #" + id + " aktif/pasif durumu değiştirildi.");
        return ResponseEntity.ok(Map.of("mesaj", "Personel durumu güncellendi."));
    }

    // 4. REZERVASYON YÖNETİMİ & CHECK-IN / CHECK-OUT
    @SuppressWarnings("unchecked")
    @GetMapping("/rezervasyonlar")
    public ResponseEntity<List<Object>> tumRezervasyonlar() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT r.id, m.ad || ' ' || m.soyad, o.oda_numarasi, r.oda_id, r.giris_tarihi, r.cikis_tarihi, " +
                "r.kisi_sayisi, r.toplam_tutar, r.durum " +
                "FROM rezervasyon r " +
                "JOIN misafir m ON r.misafir_id = m.id " +
                "JOIN oda o ON r.oda_id = o.id " +
                "ORDER BY r.id DESC LIMIT 60")
                .getResultList();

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
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @PutMapping("/rezervasyonlar/{id}/durum")
    @Transactional
    public ResponseEntity<Object> rezervasyonDurumGuncelle(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            Authentication auth) {

        String yeniDurum = body.get("durum");
        entityManager.createNativeQuery("UPDATE rezervasyon SET durum = :durum WHERE id = :id")
                .setParameter("durum", yeniDurum)
                .setParameter("id", id)
                .executeUpdate();

        // Check-in ise odayı 'dolu', check-out ise 'temizlikte', iptal ise 'bos' yap
        if ("aktif".equals(yeniDurum)) {
            entityManager.createNativeQuery("UPDATE oda SET durum = 'dolu' WHERE id = (SELECT oda_id FROM rezervasyon WHERE id = :id)")
                    .setParameter("id", id).executeUpdate();
        } else if ("tamamlandi".equals(yeniDurum)) {
            entityManager.createNativeQuery("UPDATE oda SET durum = 'temizlikte' WHERE id = (SELECT oda_id FROM rezervasyon WHERE id = :id)")
                    .setParameter("id", id).executeUpdate();
        } else if ("iptal".equals(yeniDurum)) {
            entityManager.createNativeQuery("UPDATE oda SET durum = 'bos' WHERE id = (SELECT oda_id FROM rezervasyon WHERE id = :id)")
                    .setParameter("id", id).executeUpdate();
        }

        logKaydet(auth, "REZERVASYON_DURUM", "Rezervasyon #" + id + " -> " + yeniDurum);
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
