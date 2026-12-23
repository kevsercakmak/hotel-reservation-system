package com.hotel.reservation.service;

import com.hotel.reservation.dto.CheckOutRequest;
import com.hotel.reservation.entity.Konaklama;
import com.hotel.reservation.entity.Oda;
import com.hotel.reservation.entity.Odeme;
import com.hotel.reservation.entity.Personel;
import com.hotel.reservation.entity.Rezervasyon;
import com.hotel.reservation.repository.KonaklamaRepository;
import com.hotel.reservation.repository.OdaRepository;
import com.hotel.reservation.repository.OdemeRepository;
import com.hotel.reservation.repository.PersonelRepository;
import com.hotel.reservation.repository.RezervasyonRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CheckOutService {

    private static final Set<String> GECERLI_ODEME_TURLERI = Set.of("nakit", "kart", "havale", "eft");

    private final KonaklamaRepository konaklamaRepository;
    private final OdemeRepository odemeRepository;
    private final OdaRepository odaRepository;
    private final PersonelRepository personelRepository;
    private final RezervasyonRepository rezervasyonRepository;

    @Autowired(required = false)
    private TemizlikOtomasyonService temizlikOtomasyonService;

    @Autowired(required = false)
    private EmailBildirimService emailBildirimService;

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

        // 2. ADIM: Oda durumunu 'temizlikte' ve rezervasyonu 'tamamlandi' olarak güncelle
        Rezervasyon rezervasyon = konaklama.getRezervasyon();
        Oda oda = rezervasyon.getOda();
        oda.setDurum("temizlikte");
        odaRepository.save(oda);

        rezervasyon.setDurum("tamamlandi");
        rezervasyonRepository.save(rezervasyon);

        // 3. ADIM: Ödeme kaydını oluştur (Hata olursa 1. ve 2. adım ROLLBACK olur)
        if (request.getOdenenTutar() == null || request.getOdenenTutar().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Ödeme tutarı 0 veya negatif olamaz! İşlem geri alınıyor (ROLLBACK).");
        }

        String odemeTuru = request.getOdemeTuru() != null ? request.getOdemeTuru().trim().toLowerCase() : "";
        if (!GECERLI_ODEME_TURLERI.contains(odemeTuru)) {
            throw new IllegalArgumentException("Geçersiz ödeme türü. İzin verilenler: nakit, kart, havale, eft.");
        }

        Odeme odeme = new Odeme();
        odeme.setKonaklama(konaklama);
        odeme.setTutar(request.getOdenenTutar());
        odeme.setOdemeTuru(odemeTuru);
        odeme.setTarih(LocalDateTime.now());
        odemeRepository.save(odeme);

        String atananPersonel = null;
        if (temizlikOtomasyonService != null) {
            atananPersonel = temizlikOtomasyonService.cikisSonrasiOtomatikPersonelAta(oda.getId(), cikisPersoneli.getAd());
        }
        if (emailBildirimService != null) {
            emailBildirimService.rezervasyonBildirimiGonder(rezervasyon.getId(), "Check-out ve Ödeme İşleminiz Tamamlandı", null);
        }

        return "Check-out başarılı. Oda (" + oda.getOdaNumarasi() + ") temizlikte durumuna alındı ve ödeme kaydedildi." +
                (atananPersonel != null ? " Temizlik için " + atananPersonel + " otomatik atandı." : "");
    }
}