package com.hotel.reservation.service;

import com.hotel.reservation.dto.OdaEkleGuncelleIstegi;
import com.hotel.reservation.entity.EkHizmet;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.OdaTipi;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.EkHizmetDeposu;
import com.hotel.reservation.repository.OdaDeposu;
import com.hotel.reservation.repository.OdaTipiDeposu;
import com.hotel.reservation.repository.PersonelDeposu;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class YoneticiServisi {

    private final OdaDeposu odaRepository;
    private final OdaTipiDeposu odaTipiRepository;
    private final EkHizmetDeposu ekHizmetRepository;
    private final PersonelDeposu personelRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public YoneticiServisi(OdaDeposu odaRepository,
                           OdaTipiDeposu odaTipiRepository,
                           EkHizmetDeposu ekHizmetRepository,
                           PersonelDeposu personelRepository) {
        this.odaRepository = odaRepository;
        this.odaTipiRepository = odaTipiRepository;
        this.ekHizmetRepository = ekHizmetRepository;
        this.personelRepository = personelRepository;
    }

    // --- ODA CRUD ---
    @Transactional
    public Oda odaEkle(OdaEkleGuncelleIstegi request) {
        if (request.getKat() != null && odaRepository.countByKat(request.getKat()) >= 8) {
            throw new IllegalStateException(request.getKat() + ". katta zaten 8 oda bulunuyor (her katta en fazla 8 oda olabilir).");
        }
        String rakamlar = request.getOdaNumarasi() != null ? request.getOdaNumarasi().replaceAll("[^0-9]", "") : "";
        if (!rakamlar.isEmpty()) {
            int sira = Integer.parseInt(rakamlar) % 100;
            if (sira < 1 || sira > 8) {
                throw new IllegalArgumentException("Her katta 8 oda bulunur; oda numarasının son iki hanesi 01–08 arasında olmalıdır (ilk 4 oda ön cephe, son 4 oda arka cephe).");
            }
        }

        OdaTipi odaTipi = odaTipiRepository.findById(request.getOdaTipiId())
                .orElseThrow(() -> new RuntimeException("Oda tipi bulunamadı: " + request.getOdaTipiId()));

        Oda oda = new Oda();
        oda.setOdaNumarasi(request.getOdaNumarasi());
        oda.setKat(request.getKat());
        oda.setOdaTipi(odaTipi);
        oda.setDurum(request.getDurum() != null ? request.getDurum() : "bos");
        oda.setManzara(FiyatlamaServisi.otomatikManzaraBelirle(request.getOdaNumarasi()));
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

    public Oda odaGuncelle(Long id, OdaEkleGuncelleIstegi request) {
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
        if (request.getManzara() != null) {
            if (request.getManzara().isBlank() || "OTOMATIK".equalsIgnoreCase(request.getManzara().trim())) {
                oda.setManzara(FiyatlamaServisi.otomatikManzaraBelirle(request.getOdaNumarasi()));
            } else {
                oda.setManzara(request.getManzara().trim());
            }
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