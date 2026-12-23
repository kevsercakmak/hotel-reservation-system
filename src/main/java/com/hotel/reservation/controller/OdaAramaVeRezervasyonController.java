package com.hotel.reservation.controller;

import com.hotel.reservation.service.EmailBildirimService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class OdaAramaVeRezervasyonController {

    @PersistenceContext
    private EntityManager entityManager;

    private final EmailBildirimService emailBildirimService;

    public OdaAramaVeRezervasyonController(EmailBildirimService emailBildirimService) {
        this.emailBildirimService = emailBildirimService;
    }

    @SuppressWarnings("unchecked")
    @GetMapping("/ek-hizmetler")
    public ResponseEntity<List<Object>> ekHizmetleriGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, hizmet_adi, birim_fiyat FROM ekhizmet ORDER BY id ASC")
                .getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("ad", r[1]);
            m.put("hizmetAdi", r[1]);
            m.put("fiyat", r[2]);
            m.put("birimFiyat", r[2]);
            m.put("aciklama", "");
            list.add(m);
        }
        return ResponseEntity.ok(list);
    }

    @SuppressWarnings("unchecked")
    @GetMapping("/odalar/ara")
    public ResponseEntity<List<Object>> gelismisOdaAra(
            @RequestParam(required = false) String giris,
            @RequestParam(required = false) String cikis,
            @RequestParam(defaultValue = "1") int yetiskin,
            @RequestParam(defaultValue = "0") int cocuk,
            @RequestParam(required = false) Double maxFiyat,
            @RequestParam(required = false) String manzara,
            @RequestParam(required = false) String tip,
            @RequestParam(required = false) String durum) {

        int toplamKisi = Math.max(1, yetiskin + cocuk);

        if (giris != null && !giris.isBlank()) {
            LocalDate d1 = LocalDate.parse(giris);
            if (d1.isBefore(LocalDate.now())) {
                throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
            }
            if (cikis != null && !cikis.isBlank()) {
                LocalDate d2 = LocalDate.parse(cikis);
                if (!d2.isAfter(d1)) {
                    throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
                }
            }
        }

        StringBuilder sql = new StringBuilder(
                "SELECT o.id, o.oda_numarasi, o.kat, o.durum, " +
                "COALESCE(o.metrekare, 32), COALESCE(o.yatak_tipi, 'Çift Kişilik'), " +
                "COALESCE(o.manzara, 'Şehir Manzarası'), COALESCE(o.aciklama, t.aciklama, ''), " +
                "t.tip_adi, t.temel_fiyat, t.kapasite, " +
                "(SELECT url FROM oda_gorselleri g WHERE g.oda_id = o.id ORDER BY g.sira ASC, g.id ASC LIMIT 1) AS kapak_url " +
                "FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id " +
                "WHERE t.kapasite >= :kapasite AND o.durum <> 'bakimda' "
        );

        if (maxFiyat != null && maxFiyat > 0) {
            sql.append("AND t.temel_fiyat <= :maxFiyat ");
        }
        if (manzara != null && !manzara.isBlank() && !"ALL".equalsIgnoreCase(manzara)) {
            sql.append("AND LOWER(COALESCE(o.manzara, '')) LIKE LOWER(:manzara) ");
        }
        if (tip != null && !tip.isBlank() && !"ALL".equalsIgnoreCase(tip)) {
            sql.append("AND LOWER(t.tip_adi) LIKE LOWER(:tip) ");
        }
        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            sql.append("AND o.durum = :durum ");
        }
        if (giris != null && !giris.isBlank() && cikis != null && !cikis.isBlank()) {
            sql.append(
                "AND NOT EXISTS (" +
                "  SELECT 1 FROM rezervasyon r " +
                "  WHERE r.oda_id = o.id AND r.durum IN ('beklemede', 'onayli', 'aktif') " +
                "  AND r.giris_tarihi < CAST(:cikis AS DATE) AND r.cikis_tarihi > CAST(:giris AS DATE)" +
                ") "
            );
        }
        sql.append("ORDER BY o.oda_numarasi ASC");

        var query = entityManager.createNativeQuery(sql.toString())
                .setParameter("kapasite", toplamKisi);

        if (maxFiyat != null && maxFiyat > 0) query.setParameter("maxFiyat", maxFiyat);
        if (manzara != null && !manzara.isBlank() && !"ALL".equalsIgnoreCase(manzara)) {
            query.setParameter("manzara", "%" + manzara.trim() + "%");
        }
        if (tip != null && !tip.isBlank() && !"ALL".equalsIgnoreCase(tip)) {
            query.setParameter("tip", "%" + tip.trim() + "%");
        }
        if (durum != null && !durum.isBlank() && !"ALL".equalsIgnoreCase(durum)) {
            query.setParameter("durum", durum.trim().toLowerCase(Locale.ENGLISH));
        }
        if (giris != null && !giris.isBlank() && cikis != null && !cikis.isBlank()) {
            query.setParameter("giris", giris);
            query.setParameter("cikis", cikis);
        }

        List<Object[]> rows = query.getResultList();
        List<Object> sonuc = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("odaNumarasi", r[1]);
            m.put("kat", r[2]);
            m.put("durum", r[3]);
            m.put("metrekare", r[4]);
            m.put("yatakTipi", r[5]);
            m.put("manzara", r[6]);
            m.put("aciklama", r[7]);
            m.put("tipAdi", r[8]);
            m.put("temelFiyat", r[9]);
            m.put("kapasite", r[10]);
            m.put("kapakUrl", r[11]);
            sonuc.add(m);
        }
        return ResponseEntity.ok(sonuc);
    }

    @SuppressWarnings("unchecked")
    @PostMapping("/rezervasyonlar/detayli")
    @Transactional
    public ResponseEntity<Object> detayliRezervasyonOlustur(
            @RequestBody Map<String, Object> req,
            Authentication auth) {

        if (req.get("odaId") == null || req.get("girisTarihi") == null || req.get("cikisTarihi") == null) {
            throw new IllegalArgumentException("Oda ID, giriş tarihi ve çıkış tarihi zorunludur.");
        }

        Long odaId = Long.valueOf(req.get("odaId").toString());
        Long requestedMisafirId = req.get("misafirId") != null ? Long.valueOf(req.get("misafirId").toString()) : null;
        Long misafirId = resolveMisafirId(requestedMisafirId, auth);

        LocalDate giris = LocalDate.parse(req.get("girisTarihi").toString());
        LocalDate cikis = LocalDate.parse(req.get("cikisTarihi").toString());
        int kisiSayisi = req.get("kisiSayisi") != null ? Integer.parseInt(req.get("kisiSayisi").toString()) : 2;
        String kuponKodu = req.get("kuponKodu") != null ? req.get("kuponKodu").toString().trim() : null;

        if (kisiSayisi < 1) {
            throw new IllegalArgumentException("Kişi sayısı en az 1 olmalıdır.");
        }
        if (giris.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (!cikis.isAfter(giris)) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden en az 1 gün sonra olmalıdır.");
        }

        // Müşteri iletişim bilgilerini (telefon, e-posta, adres) doğrula ve güncelle
        String telefon = req.get("telefon") != null ? req.get("telefon").toString().trim() : null;
        String eposta = req.get("eposta") != null ? req.get("eposta").toString().trim() : null;
        String adres = req.get("adres") != null ? req.get("adres").toString().trim() : null;

        if (eposta != null && !eposta.isBlank()) {
            if (!eposta.contains("@")) {
                throw new IllegalArgumentException("Lütfen geçerli bir e-posta adresi girin.");
            }
            Number baskaMail = (Number) entityManager.createNativeQuery(
                    "SELECT COUNT(*) FROM misafir WHERE LOWER(eposta) = LOWER(:ep) AND id <> :mid")
                    .setParameter("ep", eposta)
                    .setParameter("mid", misafirId)
                    .getSingleResult();
            if (baskaMail.longValue() > 0) {
                throw new IllegalArgumentException("Bu e-posta adresi başka bir misafir hesabına kayıtlı.");
            }
        }
        if ((telefon != null && !telefon.isBlank()) || (eposta != null && !eposta.isBlank()) || (adres != null && !adres.isBlank())) {
            entityManager.createNativeQuery(
                    "UPDATE misafir SET " +
                    "telefon = COALESCE(NULLIF(:tel, ''), telefon), " +
                    "eposta = COALESCE(NULLIF(:ep, ''), eposta), " +
                    "adres = COALESCE(NULLIF(:adr, ''), adres) " +
                    "WHERE id = :mid")
                    .setParameter("tel", telefon != null ? telefon : "")
                    .setParameter("ep", eposta != null ? eposta : "")
                    .setParameter("adr", adres != null ? adres : "")
                    .setParameter("mid", misafirId)
                    .executeUpdate();
        }

        // 1. Veritabanı kilidi (FOR UPDATE) ile eşzamanlı overbooking engelleme
        List<Object[]> odaInfo = entityManager.createNativeQuery(
                "SELECT o.id, t.temel_fiyat, t.kapasite, o.durum, o.oda_tipi_id " +
                "FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id WHERE o.id = :odaId FOR UPDATE")
                .setParameter("odaId", odaId)
                .getResultList();

        if (odaInfo.isEmpty()) {
            throw new IllegalArgumentException("Seçilen oda bulunamadı.");
        }

        String odaDurum = odaInfo.get(0)[3] != null ? odaInfo.get(0)[3].toString() : "bos";
        if ("bakimda".equalsIgnoreCase(odaDurum)) {
            throw new IllegalStateException("Bakımda olan bir odaya rezervasyon yapılamaz.");
        }

        BigDecimal bazFiyat = new BigDecimal(odaInfo.get(0)[1].toString());
        int kapasite = ((Number) odaInfo.get(0)[2]).intValue();
        Long odaTipiId = ((Number) odaInfo.get(0)[4]).longValue();

        if (kisiSayisi > kapasite) {
            throw new IllegalArgumentException("Kişi sayısı oda kapasitesini (" + kapasite + ") aşıyor.");
        }

        // 2. Tarih çakışma kontrolü
        Number cakisma = (Number) entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM rezervasyon WHERE oda_id = :odaId AND durum IN ('beklemede', 'onayli', 'aktif') " +
                "AND giris_tarihi < :cikis AND cikis_tarihi > :giris")
                .setParameter("odaId", odaId)
                .setParameter("giris", giris)
                .setParameter("cikis", cikis)
                .getSingleResult();

        if (cakisma.longValue() > 0) {
            throw new IllegalStateException("Seçilen tarihler arasında bu oda zaten rezerve edilmiş (Çakışma engellendi).");
        }

        long geceSayisi = ChronoUnit.DAYS.between(giris, cikis);

        // 3. Dinamik fiyat hesaplama (SezonFiyati + hafta sonu + opsiyonel kupon)
        BigDecimal odaToplam = BigDecimal.ZERO;
        LocalDate cur = giris;
        while (cur.isBefore(cikis)) {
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

            DayOfWeek dow = cur.getDayOfWeek();
            if (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY) {
                gunluk = gunluk.multiply(new BigDecimal("1.15"));
            }
            odaToplam = odaToplam.add(gunluk);
            cur = cur.plusDays(1);
        }
        odaToplam = odaToplam.setScale(2, RoundingMode.HALF_UP);

        int indirimOrani = 0;
        if (kuponKodu != null && !kuponKodu.isBlank()) {
            List<Object[]> kRows = entityManager.createNativeQuery(
                    "SELECT indirim_orani, COALESCE(aktif, true) FROM kampanyalar WHERE UPPER(kod) = UPPER(:kod)")
                    .setParameter("kod", kuponKodu)
                    .getResultList();
            if (kRows.isEmpty()) {
                throw new IllegalArgumentException("Geçersiz indirim kodu.");
            }
            if (!Boolean.TRUE.equals(kRows.get(0)[1])) {
                throw new IllegalArgumentException("Bu kampanya kodu şu anda pasif durumdadır.");
            }
            indirimOrani = ((Number) kRows.get(0)[0]).intValue();
            BigDecimal indirim = odaToplam.multiply(BigDecimal.valueOf(indirimOrani))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            odaToplam = odaToplam.subtract(indirim);
        }

        BigDecimal toplamTutar = odaToplam;

        // 4. Rezervasyonu kaydet
        Number yeniRezId = (Number) entityManager.createNativeQuery(
                "INSERT INTO rezervasyon (misafir_id, oda_id, giris_tarihi, cikis_tarihi, kisi_sayisi, toplam_tutar, durum) " +
                "VALUES (:misafirId, :odaId, :giris, :cikis, :kisi, :tutar, 'onayli') RETURNING id")
                .setParameter("misafirId", misafirId)
                .setParameter("odaId", odaId)
                .setParameter("giris", giris)
                .setParameter("cikis", cikis)
                .setParameter("kisi", kisiSayisi)
                .setParameter("tutar", toplamTutar)
                .getSingleResult();

        // 5. Seçilen ek hizmetleri ekle ve toplam tutarı güncelle
        Object ekObj = req.get("ekHizmetIds");
        if (ekObj instanceof List<?> ekIds && !ekIds.isEmpty()) {
            BigDecimal ekToplam = BigDecimal.ZERO;
            for (Object idObj : ekIds) {
                Long hizmetId = Long.valueOf(idObj.toString());
                List<Object> hRows = entityManager.createNativeQuery(
                        "SELECT birim_fiyat FROM ekhizmet WHERE id = :hid")
                        .setParameter("hid", hizmetId)
                        .getResultList();
                if (!hRows.isEmpty() && hRows.get(0) != null) {
                    BigDecimal hFiyat = new BigDecimal(hRows.get(0).toString());
                    ekToplam = ekToplam.add(hFiyat);
                    entityManager.createNativeQuery(
                            "INSERT INTO rezervasyon_ek_hizmet (rezervasyon_id, ek_hizmet_id, adet, toplam_tutar) " +
                            "VALUES (:rid, :hid, 1, :tutar)")
                            .setParameter("rid", yeniRezId.longValue())
                            .setParameter("hid", hizmetId)
                            .setParameter("tutar", hFiyat)
                            .executeUpdate();
                }
            }
            toplamTutar = toplamTutar.add(ekToplam);
            entityManager.createNativeQuery(
                    "UPDATE rezervasyon SET toplam_tutar = :tutar WHERE id = :rid")
                    .setParameter("tutar", toplamTutar)
                    .setParameter("rid", yeniRezId.longValue())
                    .executeUpdate();
        }

        // 6. Denetim kaydı (Audit Log) & E-posta bildirimi
        String kim = (auth != null) ? auth.getName() : "misafir_" + misafirId;
        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'REZERVASYON_OLUSTURMA', :detay)")
                .setParameter("kim", kim)
                .setParameter("detay", "Rez ID #" + yeniRezId + " - Oda ID " + odaId + " (" + giris + " / " + cikis + ")")
                .executeUpdate();

        emailBildirimService.rezervasyonBildirimiGonder(
                yeniRezId.longValue(), "Rezervasyonunuz Onaylandı",
                indirimOrani > 0 ? ("Uygulanan kampanya indirimi: %" + indirimOrani) : null);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", yeniRezId);
        resp.put("toplamTutar", toplamTutar);
        resp.put("geceSayisi", geceSayisi);
        resp.put("indirimOrani", indirimOrani);
        resp.put("durum", "onayli");
        return new ResponseEntity<>(resp, HttpStatus.CREATED);
    }

    @SuppressWarnings("unchecked")
    private Long resolveMisafirId(Long requestedMisafirId, Authentication auth) {
        if (auth == null) {
            if (requestedMisafirId == null) {
                throw new IllegalArgumentException("Misafir ID zorunludur.");
            }
            return requestedMisafirId;
        }
        boolean isStaff = auth.getAuthorities().stream().anyMatch(a -> {
            String r = a.getAuthority();
            return "ROLE_YONETICI".equals(r) || "ROLE_RESEPSIYON".equals(r) || "ROLE_PERSONEL".equals(r);
        });
        if (isStaff) {
            if (requestedMisafirId == null) {
                throw new IllegalArgumentException("Personel rezervasyonu için misafirId zorunludur.");
            }
            return requestedMisafirId;
        }
        List<Object> rows = entityManager.createNativeQuery(
                "SELECT misafir_id FROM kullanici WHERE kullanici_adi = :k")
                .setParameter("k", auth.getName())
                .getResultList();
        if (rows.isEmpty() || rows.get(0) == null) {
            throw new AccessDeniedException("Hesabınıza bağlı bir misafir kaydı bulunamadı.");
        }
        return ((Number) rows.get(0)).longValue();
    }
}
