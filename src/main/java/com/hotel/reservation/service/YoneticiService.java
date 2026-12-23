package com.hotel.reservation.service;

import com.hotel.reservation.dto.OdaEkleGuncelleRequest;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.EkHizmetRepository;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.OdaTipiRepository;
import com.hotel.reservation.repository.PersonelRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class YoneticiService {

    private final OdaRepository odaRepository;
    private final OdaTipiRepository odaTipiRepository;
    private final EkHizmetRepository ekHizmetRepository;
    private final PersonelRepository personelRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public YoneticiService(OdaRepository odaRepository,
                           OdaTipiRepository odaTipiRepository,
                           EkHizmetRepository ekHizmetRepository,
                           PersonelRepository personelRepository) {
        this.odaRepository = odaRepository;
        this.odaTipiRepository = odaTipiRepository;
        this.ekHizmetRepository = ekHizmetRepository;
        this.personelRepository = personelRepository;
    }

    // --- ODA CRUD ---
    @Transactional
    public Oda odaEkle(OdaEkleGuncelleRequest request) {
        OdaTipi odaTipi = odaTipiRepository.findById(request.getOdaTipiId())
                .orElseThrow(() -> new RuntimeException("Oda tipi bulunamadı: " + request.getOdaTipiId()));

        Oda oda = new Oda();
        oda.setOdaNumarasi(request.getOdaNumarasi());
        oda.setKat(request.getKat());
        oda.setOdaTipi(odaTipi);
        oda.setDurum(request.getDurum() != null ? request.getDurum() : "bos");
        Oda kaydedilen = odaRepository.save(oda);

        if (entityManager != null && kaydedilen.getId() != null) {
            try {
                entityManager.createNativeQuery(
                        "INSERT INTO oda_olanaklari (oda_id, olanak_id) " +
                        "SELECT :oid, id FROM olanaklar ON CONFLICT DO NOTHING")
                        .setParameter("oid", kaydedilen.getId())
                        .executeUpdate();
            } catch (Exception ignored) {}
        }
        return kaydedilen;
    }

    public Oda odaGuncelle(Long id, OdaEkleGuncelleRequest request) {
        Oda oda = odaRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Oda bulunamadı: " + id));

        OdaTipi odaTipi = odaTipiRepository.findById(request.getOdaTipiId())
                .orElseThrow(() -> new RuntimeException("Oda tipi bulunamadı: " + request.getOdaTipiId()));

        oda.setOdaNumarasi(request.getOdaNumarasi());
        oda.setKat(request.getKat());
        oda.setOdaTipi(odaTipi);
        if (request.getDurum() != null) {
            oda.setDurum(request.getDurum());
        }
        return odaRepository.save(oda);
    }

    public void odaSil(Long id) {
        if (!odaRepository.existsById(id)) {
            throw new RuntimeException("Silinecek oda bulunamadı: " + id);
        }
        odaRepository.deleteById(id);
    }

    // --- EK HİZMET CRUD ---
    public EkHizmet ekHizmetEkle(EkHizmet ekHizmet) {
        return ekHizmetRepository.save(ekHizmet);
    }

    public void ekHizmetSil(Long id) {
        ekHizmetRepository.deleteById(id);
    }

    // --- PERSONEL CRUD ---
    public Personel personelEkle(Personel personel) {
        return personelRepository.save(personel);
    }

    public void personelSil(Long id) {
        personelRepository.deleteById(id);
    }
}