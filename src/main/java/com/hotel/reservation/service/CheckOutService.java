package com.hotel.reservation.service;

import com.hotel.reservation.dto.CheckOutRequest;
import com.hotel.reservation.entity.Konaklama;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Odeme;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.repository.KonaklamaRepository;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.OdemeRepository;
import com.hotel.reservation.repository.PersonelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class CheckOutService {

    private final KonaklamaRepository konaklamaRepository;
    private final OdemeRepository odemeRepository;
    private final OdaRepository odaRepository;
    private final PersonelRepository personelRepository;

    @Transactional(rollbackFor = Exception.class)
    public String checkOutYap(CheckOutRequest request) {
        // 1. ADIM: Konaklamayı ve çıkış yapacak personeli bul
        Konaklama konaklama = konaklamaRepository.findById(request.getKonaklamaId())
                .orElseThrow(() -> new RuntimeException("Konaklama kaydı bulunamadı!"));

        if (konaklama.getGercekCikisZamani() != null) {
            throw new IllegalStateException("Bu konaklama zaten kapatılmış.");
        }

        Personel cikisPersoneli = personelRepository.findById(request.getCikisYapanPersonelId())
                .orElseThrow(() -> new RuntimeException("Personel bulunamadı!"));

        konaklama.setGercekCikisZamani(LocalDateTime.now());
        konaklama.setCikisYapanPersonel(cikisPersoneli);
        konaklamaRepository.save(konaklama);

        // 2. ADIM: Oda durumunu 'temizlikte' olarak güncelle
        Oda oda = konaklama.getRezervasyon().getOda();
        oda.setDurum("temizlikte");
        odaRepository.save(oda);

        // 3. ADIM: Ödeme kaydını oluştur (Hata olursa 1. ve 2. adım ROLLBACK olur)
        if (request.getOdenenTutar() == null || request.getOdenenTutar().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0 veya negatif olamaz! İşlem geri alınıyor (ROLLBACK).");
        }

        Odeme odeme = new Odeme();
        odeme.setKonaklama(konaklama);
        odeme.setTutar(request.getOdenenTutar());
        odeme.setOdemeTuru(request.getOdemeTuru());
        odeme.setTarih(LocalDateTime.now());
        odemeRepository.save(odeme);

        return "Check-out başarılı. Oda (" + oda.getOdaNumarasi() + ") temizlikte durumuna alındı ve ödeme kaydedildi.";
    }
}