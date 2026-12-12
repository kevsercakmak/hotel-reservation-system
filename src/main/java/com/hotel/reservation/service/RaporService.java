package com.hotel.reservation.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class RaporService {

    @PersistenceContext
    private EntityManager entityManager;

    @SuppressWarnings("unchecked")
    public List<Object> gunlukGirisCikisRaporu() {
        List<Object[]> rows = entityManager
                .createNativeQuery("SELECT * FROM vw_bugun_giris_cikis")
                .getResultList();

        List<Object> sonuc = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rezervasyonId", row[0]);
            item.put("misafirAdSoyad", row[1]);
            item.put("odaNumarasi", row[2]);
            item.put("girisTarihi", row[3]);
            item.put("cikisTarihi", row[4]);
            item.put("durum", row[5]);
            sonuc.add(item);
        }
        return sonuc;
    }

    @SuppressWarnings("unchecked")
    public List<Object> odaTemizlikDurumRaporu() {
        List<Object[]> rows = entityManager
                .createNativeQuery("SELECT * FROM vw_oda_temizlik_durumu")
                .getResultList();

        List<Object> sonuc = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("odaId", row[0]);
            item.put("odaNumarasi", row[1]);
            item.put("kat", row[2]);
            item.put("odaTipi", row[3]);
            item.put("durum", row[4]);
            item.put("sonTemizlikTarihi", row[5]);
            sonuc.add(item);
        }
        return sonuc;
    }

    @SuppressWarnings("unchecked")
    public List<Object> aylikGelirVeDolulukRaporu(int yil, int ay) {
        List<Object[]> rows = entityManager
                .createNativeQuery("SELECT toplam_rezervasyon, toplam_gelir, doluluk_orani FROM sp_aylik_rapor(:yil, :ay)")
                .setParameter("yil", yil)
                .setParameter("ay", ay)
                .getResultList();

        List<Object> sonuc = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("toplamRezervasyon", row[0]);
            item.put("toplamGelir", row[1]);
            item.put("dolulukOrani", row[2]);
            sonuc.add(item);
        }
        return sonuc;
    }
}
