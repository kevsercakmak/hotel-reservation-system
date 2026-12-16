package com.hotel.reservation.controller;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

@RestController
@CrossOrigin(origins = "*")
public class GelismisOtelController {

    @PersistenceContext
    private EntityManager entityManager;

    // 1. DİNAMİK FİYAT & KUPON DOĞRULAMA (Müşteri + Vitrin)
    @SuppressWarnings("unchecked")
    @GetMapping("/api/odalar/dinamik-fiyat")
    public ResponseEntity<Object> dinamikFiyatHesapla(
            @RequestParam Long odaId,
            @RequestParam String giris,
            @RequestParam String cikis,
            @RequestParam(required = false) String kuponKodu) {

        List<Object[]> odaRows = entityManager.createNativeQuery(
                "SELECT t.temel_fiyat FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id WHERE o.id = :id")
                .setParameter("id", odaId)
                .getResultList();
        if (odaRows.isEmpty()) throw new RuntimeException("Oda bulunamadı.");

        BigDecimal bazFiyat = new BigDecimal(odaRows.get(0)[0].toString());
        LocalDate d1 = LocalDate.parse(giris);
        LocalDate d2 = LocalDate.parse(cikis);
        if (!d2.isAfter(d1)) throw new RuntimeException("Çıkış tarihi girişten sonra olmalıdır.");

        BigDecimal toplam = BigDecimal.ZERO;
        LocalDate cur = d1;
        while (cur.isBefore(d2)) {
            BigDecimal gunluk = bazFiyat;
            // Yaz sezonu (Haziran-Ağustos) +%20
            int ay = cur.getMonthValue();
            if (ay >= 6 && ay <= 8) {
                gunluk = gunluk.multiply(new BigDecimal("1.20"));
            }
            // Hafta sonu (Cuma-Cumartesi) +%15
            DayOfWeek dow = cur.getDayOfWeek();
            if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                gunluk = gunluk.multiply(new BigDecimal("1.15"));
            }
            toplam = toplam.add(gunluk);
            cur = cur.plusDays(1);
        }

        toplam = toplam.setScale(2, RoundingMode.HALF_UP);
        int indirimOrani = 0;
        if (kuponKodu != null && !kuponKodu.isBlank()) {
            List<Object[]> kRows = entityManager.createNativeQuery(
                    "SELECT indirim_orani FROM kampanyalar WHERE UPPER(kod) = UPPER(:kod) AND aktif = true")
                    .setParameter("kod", kuponKodu.trim())
                    .getResultList();
            if (kRows.isEmpty()) {
                throw new RuntimeException("Geçersiz veya süresi dolmuş indirim kodu.");
            }
            indirimOrani = ((Number) kRows.get(0)[0]).intValue();
            BigDecimal indirim = toplam.multiply(BigDecimal.valueOf(indirimOrani)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            toplam = toplam.subtract(indirim);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("bazFiyat", bazFiyat);
        resp.put("indirimOrani", indirimOrani);
        resp.put("dinamikToplam", toplam);
        return ResponseEntity.ok(resp);
    }

    // 2. ONLINE ÖDEME & FATURA / MAKBUZ OLUŞTURMA
    @PostMapping("/api/odemeler/fatura")
    @Transactional
    public ResponseEntity<Object> odemeYap(@RequestBody Map<String, Object> req, Authentication auth) {
        Long rezId = Long.valueOf(req.get("rezervasyonId").toString());
        BigDecimal tutar = new BigDecimal(req.get("tutar").toString());
        String yontem = req.get("yontem") != null ? req.get("yontem").toString() : "kredi_karti";

        String faturaNo = "FTR-" + LocalDate.now().getYear() + "-" + (10000 + new Random().nextInt(90000));
        String durum = "kapida_odeme".equals(yontem) ? "bekliyor" : "odendi";

        entityManager.createNativeQuery(
                "INSERT INTO odemeler (rezervasyon_id, tutar, yontem, durum, fatura_no) " +
                "VALUES (:rid, :tutar, :yontem, :durum, :fno)")
                .setParameter("rid", rezId)
                .setParameter("tutar", tutar)
                .setParameter("yontem", yontem)
                .setParameter("durum", durum)
                .setParameter("fno", faturaNo)
                .executeUpdate();

        // Sadakat puanı kazandır (+50 puan)
        entityManager.createNativeQuery(
                "UPDATE misafir SET sadakat_puani = COALESCE(sadakat_puani, 0) + 50 " +
                "WHERE id = (SELECT misafir_id FROM rezervasyon WHERE id = :rid)")
                .setParameter("rid", rezId)
                .executeUpdate();

        logKaydet(auth, "ODEME_ALINDI", "Rez #" + rezId + " için " + tutar + " TL (" + yontem + ") - Fatura: " + faturaNo);

        Map<String, Object> fatura = new LinkedHashMap<>();
        fatura.put("faturaNo", faturaNo);
        fatura.put("rezervasyonId", rezId);
        fatura.put("tutar", tutar);
        fatura.put("yontem", yontem);
        fatura.put("durum", durum);
        return new ResponseEntity<>(fatura, HttpStatus.CREATED);
    }

    // 3. YÖNETİCİ: KAMPANYA YÖNETİMİ
    @SuppressWarnings("unchecked")
    @GetMapping("/api/yonetici/kampanyalar")
    public ResponseEntity<List<Object>> kampanyalarGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, kod, aciklama, indirim_orani, aktif FROM kampanyalar ORDER BY id DESC")
                .getResultList();
        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            list.add(Map.of("id", r[0], "kod", r[1], "aciklama", r[2], "indirimOrani", r[3], "aktif", r[4]));
        }
        return ResponseEntity.ok(list);
    }

    @PostMapping("/api/yonetici/kampanyalar")
    @Transactional
    public ResponseEntity<Object> kampanyaEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        String kod = req.get("kod").toString().toUpperCase().trim();
        String aciklama = req.get("aciklama").toString().trim();
        int oran = Integer.parseInt(req.get("indirimOrani").toString());

        entityManager.createNativeQuery(
                "INSERT INTO kampanyalar (kod, aciklama, indirim_orani, aktif) VALUES (:kod, :acik, :oran, true)")
                .setParameter("kod", kod).setParameter("acik", aciklama).setParameter("oran", oran).executeUpdate();

        logKaydet(auth, "KAMPANYA_EKLEME", kod + " (%" + oran + ")");
        return new ResponseEntity<>(Map.of("mesaj", "Kampanya oluşturuldu."), HttpStatus.CREATED);
    }

    // 4. YÖNETİCİ: MÜŞTERİ KAYITLARI (CRM)
    @SuppressWarnings("unchecked")
    @GetMapping("/api/yonetici/musteriler-crm")
    public ResponseEntity<List<Object>> musterilerCrm() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT m.id, m.ad, m.soyad, m.telefon, m.eposta, COALESCE(m.sadakat_puani, 0), " +
                "COALESCE(m.crm_notu, ''), COALESCE(m.kara_liste, false), " +
                "(SELECT COUNT(*) FROM rezervasyon r WHERE r.misafir_id = m.id) AS rez_sayisi " +
                "FROM misafir m ORDER BY m.id ASC")
                .getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("adSoyad", r[1] + " " + r[2]);
            m.put("telefon", r[3]);
            m.put("eposta", r[4]);
            m.put("sadakatPuani", r[5]);
            m.put("crmNotu", r[6]);
            m.put("karaListe", r[7]);
            m.put("rezSayisi", r[8]);
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @PutMapping("/api/yonetici/musteriler-crm/{id}")
    @Transactional
    public ResponseEntity<Object> musteriCrmGuncelle(@PathVariable Long id, @RequestBody Map<String, Object> req, Authentication auth) {
        String not = req.get("crmNotu") != null ? req.get("crmNotu").toString() : "";
        boolean karaListe = Boolean.parseBoolean(req.get("karaListe").toString());

        entityManager.createNativeQuery(
                "UPDATE misafir SET crm_notu = :not, kara_liste = :kl WHERE id = :id")
                .setParameter("not", not).setParameter("kl", karaListe).setParameter("id", id).executeUpdate();

        logKaydet(auth, "CRM_GUNCELLEME", "Misafir #" + id + " CRM notu/kara liste güncellendi.");
        return ResponseEntity.ok(Map.of("mesaj", "Müşteri CRM kaydı güncellendi."));
    }

    // 5. OPERASYON: KAT HİZMETLERİ, ARIZA & STOK
    @SuppressWarnings("unchecked")
    @GetMapping("/api/operasyon/ozet")
    public ResponseEntity<Object> operasyonOzet() {
        List<Object[]> temizlik = entityManager.createNativeQuery(
                "SELECT t.id, o.oda_numarasi, COALESCE(p.ad || ' ' || p.soyad, 'Atanmadı'), t.durum, COALESCE(t.notlar, '') " +
                "FROM temizlik_gorevleri t JOIN oda o ON t.oda_id = o.id LEFT JOIN personel p ON t.personel_id = p.id ORDER BY t.id DESC LIMIT 20")
                .getResultList();

        List<Object[]> arizalar = entityManager.createNativeQuery(
                "SELECT a.id, o.oda_numarasi, a.aciklama, a.oncelik, a.durum " +
                "FROM ariza_talepleri a JOIN oda o ON a.oda_id = o.id ORDER BY a.id DESC LIMIT 20")
                .getResultList();

        List<Object[]> stoklar = entityManager.createNativeQuery(
                "SELECT id, urun_adi, kategori, miktar, kritik_esik FROM stok_kalemleri ORDER BY id ASC")
                .getResultList();

        List<Object> tList = new ArrayList<>();
        for (Object[] r : temizlik) tList.add(Map.of("id", r[0], "odaNo", r[1], "personel", r[2], "durum", r[3], "notlar", r[4]));

        List<Object> aList = new ArrayList<>();
        for (Object[] r : arizalar) aList.add(Map.of("id", r[0], "odaNo", r[1], "aciklama", r[2], "oncelik", r[3], "durum", r[4]));

        List<Object> sList = new ArrayList<>();
        for (Object[] r : stoklar) sList.add(Map.of("id", r[0], "urunAdi", r[1], "kategori", r[2], "miktar", r[3], "kritikEsik", r[4]));

        return ResponseEntity.ok(Map.of("temizlik", tList, "arizalar", aList, "stoklar", sList));
    }

    @PostMapping("/api/operasyon/temizlik-ata")
    @Transactional
    public ResponseEntity<Object> temizlikGoreviAta(@RequestBody Map<String, Object> req, Authentication auth) {
        Long odaId = Long.valueOf(req.get("odaId").toString());
        Long personelId = Long.valueOf(req.get("personelId").toString());
        String notlar = req.get("notlar") != null ? req.get("notlar").toString() : "Standart oda temizliği";

        entityManager.createNativeQuery(
                "INSERT INTO temizlik_gorevleri (oda_id, personel_id, durum, notlar) VALUES (:oid, :pid, 'devam_ediyor', :not)")
                .setParameter("oid", odaId).setParameter("pid", personelId).setParameter("not", notlar).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'temizlikte' WHERE id = :oid")
                .setParameter("oid", odaId).executeUpdate();

        logKaydet(auth, "TEMIZLIK_ATAMA", "Oda ID #" + odaId + " -> Personel ID #" + personelId);
        return new ResponseEntity<>(Map.of("mesaj", "Temizlik görevi personele atandı."), HttpStatus.CREATED);
    }

    @PostMapping("/api/operasyon/ariza-ekle")
    @Transactional
    public ResponseEntity<Object> arizaEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        Long odaId = Long.valueOf(req.get("odaId").toString());
        String aciklama = req.get("aciklama").toString();
        String oncelik = req.get("oncelik") != null ? req.get("oncelik").toString() : "orta";

        entityManager.createNativeQuery(
                "INSERT INTO ariza_talepleri (oda_id, aciklama, oncelik, durum) VALUES (:oid, :acik, :onc, 'acik')")
                .setParameter("oid", odaId).setParameter("acik", aciklama).setParameter("onc", oncelik).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'bakimda' WHERE id = :oid")
                .setParameter("oid", odaId).executeUpdate();

        logKaydet(auth, "ARIZA_KAYDI", "Oda ID #" + odaId + ": " + aciklama);
        return new ResponseEntity<>(Map.of("mesaj", "Arıza/bakım kaydı oluşturuldu."), HttpStatus.CREATED);
    }

    @PutMapping("/api/operasyon/stok/{id}")
    @Transactional
    public ResponseEntity<Object> stokGuncelle(@PathVariable Long id, @RequestBody Map<String, Integer> body, Authentication auth) {
        int yeniMiktar = body.get("miktar");
        entityManager.createNativeQuery("UPDATE stok_kalemleri SET miktar = :m WHERE id = :id")
                .setParameter("m", yeniMiktar).setParameter("id", id).executeUpdate();
        logKaydet(auth, "STOK_GUNCELLEME", "Stok ID #" + id + " yeni miktar: " + yeniMiktar);
        return ResponseEntity.ok(Map.of("mesaj", "Stok güncellendi."));
    }

    private void logKaydet(Authentication auth, String islem, String detay) {
        String kim = (auth != null) ? auth.getName() : "system";
        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, :islem, :detay)")
                .setParameter("kim", kim).setParameter("islem", islem).setParameter("detay", detay).executeUpdate();
    }
}
