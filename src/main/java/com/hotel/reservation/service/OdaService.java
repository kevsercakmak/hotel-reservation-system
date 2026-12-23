package com.hotel.reservation.service;

import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.OdaTipiRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class OdaService {

    private final OdaRepository odaRepository;
    private final OdaTipiRepository odaTipiRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public List<Oda> tumOdalar() {
        List<Oda> odalar = odaRepository.findAll(Sort.by(Sort.Direction.ASC, "odaNumarasi"));
        kapakGorselleriniDoldur(odalar);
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
        return odalar;
    }

    public List<OdaTipi> tumOdaTipleri() {
        return odaTipiRepository.findAll(Sort.by(Sort.Direction.ASC, "id"));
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