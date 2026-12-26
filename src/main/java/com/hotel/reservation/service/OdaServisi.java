package com.hotel.reservation.service;

import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.repository.OdaDeposu;
import com.hotel.reservation.repository.OdaTipiDeposu;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OdaServisi {

    private final OdaDeposu odaRepository;
    private final OdaTipiDeposu odaTipiRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public List<Oda> tumOdalar() {
        List<Oda> odalar = odaRepository.findAll(Sort.by(Sort.Direction.ASC, "odaNumarasi"));
        kapakGorselleriniDoldur(odalar);
        fiyatlariDoldur(odalar);
        return odalar;
    }

    public List<Oda> musaitOdalariGetir(LocalDate girisTarihi, LocalDate cikisTarihi) {
        if (girisTarihi.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Giriş tarihi bugünden önce olamaz.");
        }
        if (cikisTarihi.isBefore(girisTarihi) || cikisTarihi.isEqual(girisTarihi)) {
            throw new IllegalArgumentException("Çıkış tarihi giriş tarihinden sonra olmalıdır.");
        }
        List<Oda> odalar = odaRepository.findMusaitOdalar(girisTarihi, cikisTarihi);
        kapakGorselleriniDoldur(odalar);
        fiyatlariDoldur(odalar);
        return odalar;
    }

    private void fiyatlariDoldur(List<Oda> odalar) {
        if (odalar == null) return;
        for (Oda oda : odalar) {
            String manzara = (oda.getManzara() != null && !oda.getManzara().isBlank())
                    ? oda.getManzara()
                    : FiyatlamaServisi.otomatikManzaraBelirle(oda.getOdaNumarasi());
            oda.setManzara(manzara);
            BigDecimal temel = oda.getOdaTipi() != null ? oda.getOdaTipi().getTemelFiyat() : BigDecimal.ZERO;
            BigDecimal katFarki = FiyatlamaServisi.katFarkiHesapla(oda.getKat());
            BigDecimal manzaraFarki = FiyatlamaServisi.manzaraFarkiHesapla(manzara);
            oda.setKatFarki(katFarki);
            oda.setManzaraFarki(manzaraFarki);
            oda.setGuncelFiyat(FiyatlamaServisi.odaGecelikFiyatHesapla(temel, oda.getKat(), manzara));
        }
    }

    public List<OdaTipi> tumOdaTipleri() {
        return odaTipiRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> fiyatPolitikasiGetir() {
        List<OdaTipi> tipler = tumOdaTipleri();
        int maxKat = 4;
        List<Map<String, Object>> sezonlar = new ArrayList<>();
        List<Map<String, Object>> ekHizmetler = new ArrayList<>();

        if (entityManager != null) {
            try {
                Object maxKatObj = entityManager.createNativeQuery("SELECT COALESCE(MAX(kat), 4) FROM oda").getSingleResult();
                if (maxKatObj instanceof Number n) {
                    maxKat = Math.max(4, n.intValue());
                }
            } catch (Exception ignored) {}

            try {
                List<Object[]> sRows = entityManager.createNativeQuery(
                        "SELECT sf.id, t.tip_adi, sf.baslangic_tarihi, sf.bitis_tarihi, sf.gecelik_fiyat " +
                        "FROM sezonfiyati sf JOIN odatipi t ON sf.oda_tipi_id = t.id " +
                        "ORDER BY sf.baslangic_tarihi ASC, t.id ASC")
                        .getResultList();
                for (Object[] r : sRows) {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("id", r[0]);
                    s.put("tipAdi", r[1]);
                    s.put("baslangicTarihi", r[2] != null ? r[2].toString() : null);
                    s.put("bitisTarihi", r[3] != null ? r[3].toString() : null);
                    s.put("gecelikFiyat", r[4]);
                    sezonlar.add(s);
                }
            } catch (Exception ignored) {}

            try {
                List<Object[]> hRows = entityManager.createNativeQuery(
                        "SELECT id, hizmet_adi, birim_fiyat FROM ekhizmet ORDER BY id ASC")
                        .getResultList();
                for (Object[] r : hRows) {
                    Map<String, Object> h = new LinkedHashMap<>();
                    h.put("id", r[0]);
                    h.put("hizmetAdi", r[1]);
                    h.put("birimFiyat", r[2]);
                    ekHizmetler.add(h);
                }
            } catch (Exception ignored) {}
        }

        Map<String, Object> sonuc = new LinkedHashMap<>();
        sonuc.put("katBasinaFark", FiyatlamaServisi.KAT_BASINA_FARK);
        sonuc.put("denizManzaraFarki", FiyatlamaServisi.DENIZ_MANZARA_FARKI);
        sonuc.put("ormanManzaraFarki", BigDecimal.ZERO.setScale(2));
        sonuc.put("katBasinaOdaSayisi", 8);
        sonuc.put("maxKat", maxKat);
        sonuc.put("yazCarpaniYuzde", 20);
        sonuc.put("haftaSonuCarpaniYuzde", 15);
        sonuc.put("odaTipleri", tipler);
        sonuc.put("sezonFiyatlari", sezonlar);
        sonuc.put("ekHizmetler", ekHizmetler);
        return sonuc;
    }

    @SuppressWarnings("unchecked")
    private void kapakGorselleriniDoldur(List<Oda> odalar) {
        if (odalar == null || odalar.isEmpty() || entityManager == null) {
            return;
        }
        try {
            List<Object[]> rows = entityManager.createNativeQuery(
                    "SELECT DISTINCT ON (oda_id) oda_id, url FROM oda_gorselleri ORDER BY oda_id, sira ASC, id ASC")
                    .getResultList();
            Map<Long, String> kapakMap = new HashMap<>();
            for (Object[] r : rows) {
                if (r[0] != null && r[1] != null) {
                    kapakMap.put(((Number) r[0]).longValue(), r[1].toString());
                }
            }
            for (Oda oda : odalar) {
                oda.setKapakUrl(kapakMap.get(oda.getId()));
            }
        } catch (Exception ignored) {
            // oda_gorselleri tablosu henüz yoksa varsayılan görseller kullanılır
        }
    }
}