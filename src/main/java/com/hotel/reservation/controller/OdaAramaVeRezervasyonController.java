package com.hotel.reservation.controller;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class OdaAramaVeRezervasyonController {

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    @GetMapping("/ek-hizmetler")
    public ResponseEntity<List<Object>> ekHizmetleriGetir() {
        List<Object[]> rows = entityManager.createNativeQuery(
                "SELECT id, ad, fiyat, aciklama FROM ek_hizmetler ORDER BY id ASC")
                .getResultList();

        List<Object> list = new ArrayList<>();
        for (Object[] r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r[0]);
            m.put("ad", r[1]);
            m.put("fiyat", r[2]);
            m.put("aciklama", r[3]);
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
            @RequestParam(required = false) String tip) {

        int toplamKisi = yetiskin + cocuk;

        StringBuilder sql = new StringBuilder(
                "SELECT o.id, o.oda_numarasi, o.kat, o.durum, " +
                "COALESCE(o.metrekare, 32), COALESCE(o.yatak_tipi, 'Çift Kişilik'), " +
                "COALESCE(o.manzara, 'Şehir Manzarası'), COALESCE(o.aciklama, ''), " +
                "t.tip_adi, t.temel_fiyat, t.kapasite, " +
                "(SELECT url FROM oda_gorselleri g WHERE g.oda_id = o.id ORDER BY g.sira ASC LIMIT 1) AS kapak_url " +
                "FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id " +
                "WHERE t.kapasite >= :kapasite "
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

        Long odaId = Long.valueOf(req.get("odaId").toString());
        Long misafirId = req.get("misafirId") != null ? Long.valueOf(req.get("misafirId").toString()) : 1L;
        LocalDate giris = LocalDate.parse(req.get("girisTarihi").toString());
        LocalDate cikis = LocalDate.parse(req.get("cikisTarihi").toString());
        int kisiSayisi = req.get("kisiSayisi") != null ? Integer.parseInt(req.get("kisiSayisi").toString()) : 2;

        if (!cikis.isAfter(giris)) {
            throw new RuntimeException("Çıkış tarihi giriş tarihinden en az 1 gün sonra olmalıdır.");
        }

        // 1. Veritabanı kilidi (FOR UPDATE) ile eşzamanlı overbooking engelleme
        List<Object[]> odaInfo = entityManager.createNativeQuery(
                "SELECT o.id, t.temel_fiyat, t.kapasite FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id WHERE o.id = :odaId FOR UPDATE")
                .setParameter("odaId", odaId)
                .getResultList();

        if (odaInfo.isEmpty()) {
            throw new RuntimeException("Seçilen oda bulunamadı.");
        }

        BigDecimal gecelikFiyat = new BigDecimal(odaInfo.get(0)[1].toString());
        int kapasite = ((Number) odaInfo.get(0)[2]).intValue();
        if (kisiSayisi > kapasite) {
            throw new RuntimeException("Kişi sayısı oda kapasitesini (" + kapasite + ") aşıyor.");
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
            throw new RuntimeException("Seçilen tarihler arasında bu oda zaten rezerve edilmiş (Çakışma engellendi).");
        }

        long geceSayisi = ChronoUnit.DAYS.between(giris, cikis);
        BigDecimal toplamTutar = gecelikFiyat.multiply(BigDecimal.valueOf(geceSayisi));

        // 3. Rezervasyonu kaydet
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

        // 4. Seçilen ek hizmetleri ekle ve toplam tutarı güncelle
        Object ekObj = req.get("ekHizmetIds");
        if (ekObj instanceof List<?> ekIds && !ekIds.isEmpty()) {
            BigDecimal ekToplam = BigDecimal.ZERO;
            for (Object idObj : ekIds) {
                Long hizmetId = Long.valueOf(idObj.toString());
                List<Object[]> hRows = entityManager.createNativeQuery(
                        "SELECT fiyat FROM ek_hizmetler WHERE id = :hid")
                        .setParameter("hid", hizmetId)
                        .getResultList();
                if (!hRows.isEmpty()) {
                    BigDecimal hFiyat = new BigDecimal(hRows.get(0)[0].toString());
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

        // 5. Denetim kaydı (Audit Log)
        String kim = (auth != null) ? auth.getName() : "misafir_" + misafirId;
        entityManager.createNativeQuery(
                "INSERT INTO audit_logs (kim, ne_yapti, detay) VALUES (:kim, 'REZERVASYON_OLUSTURMA', :detay)")
                .setParameter("kim", kim)
                .setParameter("detay", "Rez ID #" + yeniRezId + " - Oda ID " + odaId + " (" + giris + " / " + cikis + ")")
                .executeUpdate();

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", yeniRezId);
        resp.put("toplamTutar", toplamTutar);
        resp.put("geceSayisi", geceSayisi);
        resp.put("durum", "onayli");
        return new ResponseEntity<>(resp, HttpStatus.CREATED);
    }
}
