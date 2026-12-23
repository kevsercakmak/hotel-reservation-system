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
                "SELECT t.temel_fiyat, o.oda_tipi_id FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id WHERE o.id = :id")
                .setParameter("id", odaId)
                .getResultList();
        if (odaRows.isEmpty()) throw new IllegalArgumentException("Oda bulunamadı.");

        BigDecimal bazFiyat = new BigDecimal(odaRows.get(0)[0].toString());
        Long odaTipiId = ((Number) odaRows.get(0)[1]).longValue();
        LocalDate d1 = LocalDate.parse(giris);
        LocalDate d2 = LocalDate.parse(cikis);
        if (d1.isBefore(LocalDate.now())) throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        if (!d2.isAfter(d1)) throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");

        BigDecimal hamToplam = BigDecimal.ZERO;
        LocalDate cur = d1;
        while (cur.isBefore(d2)) {
            List<Object> sezonRows = entityManager.createNativeQuery(
                    "SELECT gecelik_fiyat FROM sezonfiyati WHERE oda_tipi_id = :tid AND :tarih BETWEEN baslangic_tarihi AND bitis_tarihi LIMIT 1")
                    .setParameter("tid", odaTipiId)
                    .setParameter("tarih", cur)
                    .getResultList();

            BigDecimal gunluk;
            if (!sezonRows.isEmpty() && sezonRows.get(0) != null) {
                gunluk = new BigDecimal(sezonRows.get(0).toString());
            } else {
                gunluk = bazFiyat;
                int ay = cur.getMonthValue();
                if (ay >= 6 && ay <= 8) {
                    gunluk = gunluk.multiply(new BigDecimal("1.20"));
                }
            }
            // Hafta sonu (Cuma-Cumartesi) +%15
            DayOfWeek dow = cur.getDayOfWeek();
            if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                gunluk = gunluk.multiply(new BigDecimal("1.15"));
            }
            hamToplam = hamToplam.add(gunluk);
            cur = cur.plusDays(1);
        }

        hamToplam = hamToplam.setScale(2, RoundingMode.HALF_UP);
        BigDecimal toplam = hamToplam;
        BigDecimal indirimTutari = BigDecimal.ZERO;
        int indirimOrani = 0;
        if (kuponKodu != null && !kuponKodu.isBlank()) {
            List<Object[]> kRows = entityManager.createNativeQuery(
                    "SELECT indirim_orani, COALESCE(aktif, true) FROM kampanyalar WHERE UPPER(kod) = UPPER(:kod)")
                    .setParameter("kod", kuponKodu.trim())
                    .getResultList();
            if (kRows.isEmpty()) {
                throw new IllegalArgumentException("Geçersiz indirim kodu.");
            }
            boolean aktifMi = Boolean.TRUE.equals(kRows.get(0)[1]);
            if (!aktifMi) {
                throw new IllegalArgumentException("Bu kampanya kodu şu anda pasif durumdadır.");
            }
            indirimOrani = ((Number) kRows.get(0)[0]).intValue();
            indirimTutari = hamToplam.multiply(BigDecimal.valueOf(indirimOrani)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            toplam = hamToplam.subtract(indirimTutari);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("bazFiyat", bazFiyat);
        resp.put("hamToplam", hamToplam);
        resp.put("indirimOrani", indirimOrani);
        resp.put("indirimTutari", indirimTutari);
        resp.put("dinamikToplam", toplam);
        return ResponseEntity.ok(resp);
    }

    // 2. ONLINE ÖDEME & FATURA / MAKBUZ OLUŞTURMA
    @PostMapping("/api/odemeler/fatura")
    @Transactional
    public ResponseEntity<Object> odemeYap(@RequestBody Map<String, Object> req, Authentication auth) {
        if (req.get("rezervasyonId") == null || req.get("tutar") == null) {
            throw new IllegalArgumentException("Rezervasyon ID ve tutar zorunludur.");
        }
        Long rezId = Long.valueOf(req.get("rezervasyonId").toString());
        BigDecimal tutar = new BigDecimal(req.get("tutar").toString());
        if (tutar.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0'dan büyük olmalıdır.");
        }
        String yontem = req.get("yontem") != null ? req.get("yontem").toString().trim() : "kredi_karti";

        Number rezVar = (Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM rezervasyon WHERE id = :rid")
                .setParameter("rid", rezId)
                .getSingleResult();
        if (rezVar.longValue() == 0) {
            throw new IllegalArgumentException("Rezervasyon bulunamadı: #" + rezId);
        }

        String faturaNo = "FTR-" + LocalDate.now().getYear() + "-" + (100000 + new Random().nextInt(900000));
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
        if (req.get("kod") == null || req.get("aciklama") == null || req.get("indirimOrani") == null) {
            throw new IllegalArgumentException("Kupon kodu, açıklama ve indirim oranı zorunludur.");
        }
        String kod = req.get("kod").toString().toUpperCase(Locale.ENGLISH).trim();
        String aciklama = req.get("aciklama").toString().trim();
        int oran = Integer.parseInt(req.get("indirimOrani").toString());
        if (kod.isBlank() || aciklama.isBlank()) {
            throw new IllegalArgumentException("Kupon kodu ve açıklama boş olamaz.");
        }
        if (oran < 1 || oran > 90) {
            throw new IllegalArgumentException("İndirim oranı %1 ile %90 arasında olmalıdır.");
        }

        entityManager.createNativeQuery(
                "INSERT INTO kampanyalar (kod, aciklama, indirim_orani, aktif) VALUES (:kod, :acik, :oran, true)")
                .setParameter("kod", kod).setParameter("acik", aciklama).setParameter("oran", oran).executeUpdate();

        logKaydet(auth, "KAMPANYA_EKLEME", kod + " (%" + oran + ")");
        return new ResponseEntity<>(Map.of("mesaj", "Kampanya oluşturuldu."), HttpStatus.CREATED);
    }

    @PutMapping("/api/yonetici/kampanyalar/{id}/durum")
    @Transactional
    public ResponseEntity<Object> kampanyaDurumDegistir(@PathVariable Long id, Authentication auth) {
        int updated = entityManager.createNativeQuery(
                "UPDATE kampanyalar SET aktif = NOT COALESCE(aktif, true) WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();
        if (updated == 0) {
            throw new IllegalArgumentException("Kampanya bulunamadı: #" + id);
        }
        logKaydet(auth, "KAMPANYA_DURUM", "Kampanya #" + id + " aktif/pasif durumu değiştirildi.");
        return ResponseEntity.ok(Map.of("mesaj", "Kampanya durumu güncellendi."));
    }

    @DeleteMapping("/api/yonetici/kampanyalar/{id}")
    @Transactional
    public ResponseEntity<Object> kampanyaSil(@PathVariable Long id, Authentication auth) {
        int deleted = entityManager.createNativeQuery("DELETE FROM kampanyalar WHERE id = :id")
                .setParameter("id", id)
                .executeUpdate();
        if (deleted == 0) {
            throw new IllegalArgumentException("Kampanya bulunamadı: #" + id);
        }
        logKaydet(auth, "KAMPANYA_SILME", "Kampanya #" + id + " silindi.");
        return ResponseEntity.ok(Map.of("mesaj", "Kampanya silindi."));
    }

    @SuppressWarnings("unchecked")
    @GetMapping("/api/yonetici/eposta-bildirimleri")
    public ResponseEntity<List<Object>> epostaBildirimleri() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, alici_eposta, konu, durum, COALESCE(hata_mesaji, ''), olusturma_tarihi " +
                "FROM eposta_bildirimleri ORDER BY id DESC LIMIT 50")
                .getResultList();
        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("aliciEposta", r[1]);
            m.put("konu", r[2]);
            m.put("durum", r[3]);
            m.put("hataMesaji", r[4]);
            m.put("tarih", r[5] != null ? r[5].toString() : "");
            list.add(m);
        }
        return ResponseEntity.ok(list);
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
                "SELECT t.id, o.oda_numarasi, COALESCE(p.ad || ' ' || p.soyad, 'Atanmadı'), t.durum, COALESCE(t.notlar, ''), t.tarih " +
                "FROM temizlik_gorevleri t JOIN oda o ON t.oda_id = o.id LEFT JOIN personel p ON t.personel_id = p.id ORDER BY t.id DESC LIMIT 30")
                .getResultList();

        List<Object[]> arizalar = entityManager.createNativeQuery(
                "SELECT a.id, o.oda_numarasi, COALESCE(p.ad || ' ' || p.soyad, 'Atanmadı'), a.aciklama, a.oncelik, a.durum, a.tarih " +
                "FROM ariza_talepleri a JOIN oda o ON a.oda_id = o.id LEFT JOIN personel p ON a.personel_id = p.id ORDER BY a.id DESC LIMIT 30")
                .getResultList();

        List<Object[]> stoklar = entityManager.createNativeQuery(
                "SELECT id, urun_adi, kategori, miktar, kritik_esik FROM stok_kalemleri ORDER BY kategori ASC, urun_adi ASC")
                .getResultList();

        List<Object> tList = new ArrayList<>();
        for (Object[] r : temizlik) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("odaNo", r[1]);
            m.put("personel", r[2]);
            m.put("durum", r[3]);
            m.put("notlar", r[4]);
            m.put("tarih", r[5] != null ? r[5].toString() : "");
            tList.add(m);
        }

        List<Object> aList = new ArrayList<>();
        for (Object[] r : arizalar) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("odaNo", r[1]);
            m.put("personel", r[2]);
            m.put("aciklama", r[3]);
            m.put("oncelik", r[4]);
            m.put("durum", r[5]);
            m.put("tarih", r[6] != null ? r[6].toString() : "");
            aList.add(m);
        }

        List<Object> sList = new ArrayList<>();
        for (Object[] r : stoklar) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("urunAdi", r[1]);
            m.put("kategori", r[2]);
            m.put("miktar", r[3]);
            m.put("kritikEsik", r[4]);
            sList.add(m);
        }

        return ResponseEntity.ok(Map.of("temizlik", tList, "arizalar", aList, "stoklar", sList));
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/api/operasyon/temizlik-ata")
    @Transactional
    public ResponseEntity<Object> temizlikGoreviAta(@RequestBody Map<String, Object> req, Authentication auth) {
        if (req.get("odaId") == null || req.get("personelId") == null) {
            throw new IllegalArgumentException("Oda ve temizlik personeli seçimi zorunludur.");
        }
        Long odaId = Long.valueOf(req.get("odaId").toString());
        Long personelId = Long.valueOf(req.get("personelId").toString());
        String notlar = req.get("notlar") != null && !req.get("notlar").toString().isBlank()
                ? req.get("notlar").toString().trim()
                : "Standart oda temizliği";

        List<Object[]> pRows = entityManager.createNativeQuery(
                "SELECT gorev, COALESCE(aktif, true), ad || ' ' || soyad FROM personel WHERE id = :pid")
                .setParameter("pid", personelId)
                .getResultList();
        if (pRows.isEmpty()) {
            throw new IllegalArgumentException("Seçilen personel bulunamadı.");
        }
        String gorev = String.valueOf(pRows.get(0)[0]).toLowerCase(Locale.ENGLISH);
        boolean aktif = Boolean.TRUE.equals(pRows.get(0)[1]);
        if (!aktif) {
            throw new IllegalStateException("Pasif durumdaki personele görev atanamaz.");
        }
        if (!"temizlik".equals(gorev) && !"kat_gorevlisi".equals(gorev)) {
            throw new IllegalArgumentException("Temizlik görevi yalnızca temizlik / kat hizmetleri personeline atanabilir.");
        }

        entityManager.createNativeQuery(
                "INSERT INTO temizlik_gorevleri (oda_id, personel_id, durum, notlar) VALUES (:oid, :pid, 'devam_ediyor', :not)")
                .setParameter("oid", odaId).setParameter("pid", personelId).setParameter("not", notlar).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'temizlikte' WHERE id = :oid")
                .setParameter("oid", odaId).executeUpdate();

        logKaydet(auth, "TEMIZLIK_ATAMA", "Oda ID #" + odaId + " -> " + pRows.get(0)[2]);
        return new ResponseEntity<>(Map.of("mesaj", "Temizlik görevi " + pRows.get(0)[2] + " personeline atandı."), HttpStatus.CREATED);
    }

    @PutMapping("/api/operasyon/temizlik/{id}/tamamla")
    @Transactional
    public ResponseEntity<Object> temizlikTamamla(@PathVariable Long id, Authentication auth) {
        List<?> rows = entityManager.createNativeQuery(
                "SELECT oda_id, personel_id FROM temizlik_gorevleri WHERE id = :id")
                .setParameter("id", id)
                .getResultList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Temizlik görevi bulunamadı: #" + id);
        }
        Object[] r = (Object[]) rows.get(0);
        Long odaId = ((Number) r[0]).longValue();
        Long personelId = r[1] != null ? ((Number) r[1]).longValue() : null;

        entityManager.createNativeQuery("UPDATE temizlik_gorevleri SET durum = 'tamamlandi' WHERE id = :id")
                .setParameter("id", id).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'bos' WHERE id = :oid AND durum = 'temizlikte'")
                .setParameter("oid", odaId).executeUpdate();
        if (personelId != null) {
            entityManager.createNativeQuery(
                    "INSERT INTO temizlikkaydi (oda_id, personel_id, tarih, durum) VALUES (:oid, :pid, CURRENT_TIMESTAMP, 'tamamlandi')")
                    .setParameter("oid", odaId).setParameter("pid", personelId).executeUpdate();
        }
        logKaydet(auth, "TEMIZLIK_TAMAMLANDI", "Temizlik görevi #" + id + " tamamlandı, Oda #" + odaId + " müsait.");
        return ResponseEntity.ok(Map.of("mesaj", "Temizlik görevi tamamlandı, oda müsait durumuna alındı."));
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/api/operasyon/ariza-ekle")
    @Transactional
    public ResponseEntity<Object> arizaEkle(@RequestBody Map<String, Object> req, Authentication auth) {
        if (req.get("odaId") == null || req.get("personelId") == null || req.get("aciklama") == null) {
            throw new IllegalArgumentException("Oda, teknik servis personeli ve arıza açıklaması zorunludur.");
        }
        Long odaId = Long.valueOf(req.get("odaId").toString());
        Long personelId = Long.valueOf(req.get("personelId").toString());
        String aciklama = req.get("aciklama").toString().trim();
        if (aciklama.isBlank()) {
            throw new IllegalArgumentException("Arıza açıklaması boş olamaz.");
        }
        String oncelik = req.get("oncelik") != null ? req.get("oncelik").toString() : "orta";

        List<Object[]> pRows = entityManager.createNativeQuery(
                "SELECT gorev, COALESCE(aktif, true), ad || ' ' || soyad FROM personel WHERE id = :pid")
                .setParameter("pid", personelId)
                .getResultList();
        if (pRows.isEmpty()) {
            throw new IllegalArgumentException("Seçilen personel bulunamadı.");
        }
        String gorev = String.valueOf(pRows.get(0)[0]).toLowerCase(Locale.ENGLISH);
        boolean aktif = Boolean.TRUE.equals(pRows.get(0)[1]);
        if (!aktif) {
            throw new IllegalStateException("Pasif durumdaki personele arıza görevi atanamaz.");
        }
        if (!"teknik".equals(gorev)) {
            throw new IllegalArgumentException("Arıza / bakım görevi yalnızca teknik servis personeline atanabilir.");
        }

        entityManager.createNativeQuery(
                "INSERT INTO ariza_talepleri (oda_id, personel_id, aciklama, oncelik, durum) VALUES (:oid, :pid, :acik, :onc, 'acik')")
                .setParameter("oid", odaId).setParameter("pid", personelId).setParameter("acik", aciklama).setParameter("onc", oncelik).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'bakimda' WHERE id = :oid")
                .setParameter("oid", odaId).executeUpdate();

        logKaydet(auth, "ARIZA_KAYDI", "Oda ID #" + odaId + " -> " + pRows.get(0)[2] + ": " + aciklama);
        return new ResponseEntity<>(Map.of("mesaj", "Arıza/bakım kaydı " + pRows.get(0)[2] + " personeline atandı."), HttpStatus.CREATED);
    }

    @PutMapping("/api/operasyon/ariza/{id}/coz")
    @Transactional
    public ResponseEntity<Object> arizaCoz(@PathVariable Long id, Authentication auth) {
        List<?> rows = entityManager.createNativeQuery("SELECT oda_id FROM ariza_talepleri WHERE id = :id")
                .setParameter("id", id).getResultList();
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Arıza kaydı bulunamadı: #" + id);
        }
        Long odaId = ((Number) rows.get(0)).longValue();
        entityManager.createNativeQuery("UPDATE ariza_talepleri SET durum = 'cozuldu' WHERE id = :id")
                .setParameter("id", id).executeUpdate();
        entityManager.createNativeQuery("UPDATE oda SET durum = 'bos' WHERE id = :oid AND durum = 'bakimda'")
                .setParameter("oid", odaId).executeUpdate();

        logKaydet(auth, "ARIZA_COZULDU", "Arıza #" + id + " çözüldü, Oda #" + odaId + " müsait.");
        return ResponseEntity.ok(Map.of("mesaj", "Arıza kaydı çözüldü olarak işaretlendi, oda müsait durumuna alındı."));
    }

    @PutMapping("/api/operasyon/stok/{id}")
    @Transactional
    public ResponseEntity<Object> stokGuncelle(@PathVariable Long id, @RequestBody Map<String, Integer> body, Authentication auth) {
        if (body.get("miktar") == null || body.get("miktar") < 0) {
            throw new IllegalArgumentException("Stok miktarı negatif olamaz.");
        }
        int yeniMiktar = body.get("miktar");
        int updated = entityManager.createNativeQuery("UPDATE stok_kalemleri SET miktar = :m WHERE id = :id")
                .setParameter("m", yeniMiktar).setParameter("id", id).executeUpdate();
        if (updated == 0) {
            throw new IllegalArgumentException("Stok kalemi bulunamadı: #" + id);
        }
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
