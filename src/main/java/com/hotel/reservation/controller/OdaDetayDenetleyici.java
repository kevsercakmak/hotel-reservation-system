package com.hotel.reservation.controller;

import com.hotel.reservation.service.FiyatlamaServisi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/odalar")
public class OdaDetayDenetleyici {

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    @GetMapping("/{id}/detay")
    public ResponseEntity<Object> odaDetayGetir(@PathVariable Long id) {
        List<Object[]> odaRows = entityManager.createNativeQuery(
                "SELECT o.id, o.oda_numarasi, o.kat, o.durum, " +
                "COALESCE(o.metrekare, 32), COALESCE(o.yatak_tipi, 'Çift Kişilik Yatak'), " +
                "COALESCE(o.manzara, 'Şehir Manzarası'), COALESCE(o.aciklama, ''), " +
                "t.tip_adi, t.temel_fiyat, t.kapasite " +
                "FROM oda o JOIN odatipi t ON o.oda_tipi_id = t.id WHERE o.id = :id")
                .setParameter("id", id)
                .getResultList();

        if (odaRows.isEmpty()) {
            throw new NoSuchElementException("Belirtilen oda bulunamadı.");
        }

        Object[] r = odaRows.get(0);
        Map<String, Object> sonuc = new LinkedHashMap<>();
        sonuc.put("id", r[0]);
        sonuc.put("odaNumarasi", r[1]);
        sonuc.put("kat", r[2]);
        sonuc.put("durum", r[3]);
        sonuc.put("metrekare", r[4]);
        sonuc.put("yatakTipi", r[5]);
        sonuc.put("manzara", r[6]);
        sonuc.put("aciklama", r[7]);
        sonuc.put("tipAdi", r[8]);
        Integer katNum = r[2] != null ? ((Number) r[2]).intValue() : 1;
        String manzaraStr = r[6] != null ? r[6].toString() : "";
        BigDecimal temelFiyat = r[9] != null ? new BigDecimal(r[9].toString()) : BigDecimal.ZERO;
        BigDecimal katFarki = FiyatlamaServisi.katFarkiHesapla(katNum);
        BigDecimal manzaraFarki = FiyatlamaServisi.manzaraFarkiHesapla(manzaraStr);
        BigDecimal guncelFiyat = FiyatlamaServisi.odaGecelikFiyatHesapla(temelFiyat, katNum, manzaraStr);

        sonuc.put("temelFiyat", temelFiyat);
        sonuc.put("katFarki", katFarki);
        sonuc.put("manzaraFarki", manzaraFarki);
        sonuc.put("guncelFiyat", guncelFiyat);
        sonuc.put("kapasite", r[10]);

        // 1. Kategorili Görseller
        List<Object[]> imgRows = entityManager.createNativeQuery(
                "SELECT id, url, kategori, sira FROM oda_gorselleri WHERE oda_id = :id ORDER BY sira ASC, id ASC")
                .setParameter("id", id)
                .getResultList();

        List<Object> gorseller = new ArrayList<>();
        for (Object[] ir : imgRows) {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("id", ir[0]);
            g.put("url", ir[1]);
            g.put("kategori", ir[2]);
            g.put("sira", ir[3]);
            gorseller.add(g);
        }
        sonuc.put("gorseller", gorseller);

        // 2. Oda Olanakları (boşsa standart otel olanakları yedek olarak döner)
        List<Object[]> olanakRows = entityManager.createNativeQuery(
                "SELECT ol.id, ol.ad, ol.ikon FROM olanaklar ol " +
                "JOIN oda_olanaklari oo ON ol.id = oo.olanak_id WHERE oo.oda_id = :id ORDER BY ol.id ASC")
                .setParameter("id", id)
                .getResultList();
        if (olanakRows.isEmpty()) {
            olanakRows = entityManager.createNativeQuery(
                    "SELECT id, ad, ikon FROM olanaklar ORDER BY id ASC")
                    .getResultList();
        }

        List<Object> olanaklar = new ArrayList<>();
        for (Object[] orow : olanakRows) {
            Map<String, Object> ol = new LinkedHashMap<>();
            ol.put("id", orow[0]);
            ol.put("ad", orow[1]);
            ol.put("ikon", orow[2]);
            olanaklar.add(ol);
        }
        sonuc.put("olanaklar", olanaklar);

        // 3. Dolu Tarih Aralıkları (Takvim için)
        List<Object[]> rezRows = entityManager.createNativeQuery(
                "SELECT giris_tarihi, cikis_tarihi, durum FROM rezervasyon " +
                "WHERE oda_id = :id AND durum IN ('beklemede', 'onayli', 'aktif') " +
                "AND cikis_tarihi >= CURRENT_DATE ORDER BY giris_tarihi ASC")
                .setParameter("id", id)
                .getResultList();

        List<Object> doluTarihler = new ArrayList<>();
        for (Object[] rr : rezRows) {
            Map<String, Object> dt = new LinkedHashMap<>();
            dt.put("giris", rr[0].toString());
            dt.put("cikis", rr[1].toString());
            dt.put("durum", rr[2]);
            doluTarihler.add(dt);
        }
        sonuc.put("doluTarihler", doluTarihler);

        // 4. Odaya Ait Görünür Yorumlar
        List<Object[]> yorumRows = entityManager.createNativeQuery(
                "SELECT id, kullanici_adi, puan, yorum, yonetici_yaniti, tarih FROM degerlendirmeler " +
                "WHERE (oda_id = :id OR oda_numarasi = :odaNo) AND COALESCE(gorunur, true) = true " +
                "ORDER BY tarih DESC")
                .setParameter("id", id)
                .setParameter("odaNo", r[1].toString())
                .getResultList();

        List<Object> yorumlar = new ArrayList<>();
        double toplamPuan = 0;
        for (Object[] yr : yorumRows) {
            Map<String, Object> y = new LinkedHashMap<>();
            y.put("id", yr[0]);
            y.put("kullaniciAdi", yr[1]);
            y.put("puan", yr[2]);
            y.put("yorum", yr[3]);
            y.put("yoneticiYaniti", yr[4]);
            y.put("tarih", yr[5] != null ? yr[5].toString() : "");
            yorumlar.add(y);
            toplamPuan += ((Number) yr[2]).doubleValue();
        }
        sonuc.put("yorumlar", yorumlar);
        sonuc.put("ortalamaPuan", yorumlar.isEmpty() ? 0.0 : Math.round((toplamPuan / yorumlar.size()) * 10.0) / 10.0);

        return ResponseEntity.ok(sonuc);
    }
}
